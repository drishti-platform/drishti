---
title: Rust Module Developer Guide
audience: developers who plan to write a Drishti engine in Rust
summary: "The intended design of Rust engines for Drishti modules: a native library called in process through the foreign function and memory API, with an illustrative example. Not available yet."
---
<!--
  Project Drishti · Any data. Any domain. One grammar.

  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
  All rights reserved.

  PROPRIETARY AND CONFIDENTIAL.

  See the LICENSE file in the root of this repository for the full terms.
-->

# Rust Module Developer Guide

> **Rust engines are planned; this guide describes the intended design so authors can prepare; nothing here works in the current release.**
> No Rust module can be built, packed or installed today, there is no `module.yaml` key for it and no command below exists. Everything marked *illustrative* or *intended* may change before it ships.
> To write a module now, use [Python](PYTHON_MODULE_DEVELOPER_GUIDE.md) or [Java](JAVA_MODULE_DEVELOPER_GUIDE.md); the general rules are in the [Module Developer Guide](MODULE_DEVELOPER_GUIDE.md).

Contents: 1 Why Rust · 2 The intended design · 3 The native interface · 4 An illustrative crate · 5 Declaring it · 6 Packing and platforms · 7 Testing · 8 Python, Java or Rust · 9 How to prepare.

---

## 1. Why Rust

Most module logic does not need Rust. A few **hot paths** do: a loop over millions of numbers that runs on every request, a percentile over a long vector of scenario results, a matrix product,
a parser of a dense binary format. For these Rust gives the speed of native code with memory safety, no garbage-collection pauses and no runtime to install on the node.

The intent is narrow: **Rust for the few high-performance interactions, Python or Java for everything else.** A module that uses Rust still has its data, contracts, pages, commands and
documents exactly as any other module; only the engine's compute is native.

## 2. The intended design

```
 .dmod package ─► server loads the module
                      │
                      ├─ engine library: libmy_engine.so | my_engine.dll | libmy_engine.dylib   (a Rust cdylib)
                      │
                      └─ the server (JDK 25) binds the library's C entry points with the
                         foreign function and memory API (java.lang.foreign), in process
                              inputs   : host-owned memory, read in place (zero-copy)
                              outputs  : host-owned memory the library writes into
```

- **In process, no separate server.** The library is loaded into the server's own process. There is no socket, no serialisation and no second runtime to supervise.
- **Native library, never an executable.** Rust is built as a `cdylib`: `.so` on Linux, `.dll` on Windows, `.dylib` on macOS. No `.exe` is shipped or run anywhere.
- **Java's foreign function and memory API** (JDK 25) is the bridge. The server looks up named C functions in the library and calls them with pointers and lengths.
- **Zero-copy over host-owned memory.** The host hands the engine the address and length of each input column (the same memory the server already holds, for example an Arrow buffer)
  and the address of an output buffer it allocated. The library reads and writes in place and never frees memory it did not allocate.
- **The C ABI is the contract.** Only `extern "C"` functions with plain numbers and pointers cross the boundary: no Rust types, no panics, no allocations that outlive the call.
- **Declared in `module.yaml`.** The module names its native library like it names a Python engine today (`engines.python` in `module.yaml`), and a descriptor says what the engine reads and writes, as for every engine.

## 3. The native interface

The intended interface is deliberately small. Each engine library exports a handful of C functions:

| Function (intended) | Purpose |
|---|---|
| `drishti_abi_version() -> u32` | the interface version the library was built for; the host refuses a mismatch |
| `drishti_engine_count() -> u32`, `drishti_engine_id(i) -> *const c_char` | the engines the library holds |
| `drishti_compute_<engine>(inputs, n_inputs, out, ...) -> i32` | one call: read the input columns, write the output columns, return `0` or an error code |
| `drishti_last_error() -> *const c_char` | the words of the last refusal, for the person who asked |

Rules the library must follow: **no panic across the boundary** (catch it and return an error code), **no global mutable state** (calls arrive on any thread at the same time), **no
allocation handed to the host** (write into the buffers the host gave), **no clock, no randomness the request did not seed**, and the same inputs give the same bytes.

## 4. An illustrative crate

*Illustrative only: the names, the struct layout and the macros below show the shape of the design; none of it compiles against anything that exists today.*

`Cargo.toml`:

```toml
[package]
name = "weighted_sum"
version = "0.1.0"
edition = "2021"

[lib]
crate-type = ["cdylib"]        # a native library: .so / .dll / .dylib

[profile.release]
opt-level = 3
lto = true
panic = "abort"                # a panic must never unwind into the host
```

`src/lib.rs`: a weighted sum over two columns, and a P&L percentile of the kind a VaR engine takes (`f64` columns, read in place):

```rust
// ILLUSTRATIVE: the intended shape of an engine's native entry points.
use std::os::raw::c_char;
use std::slice;

/// A column the host owns: an address and a length. Read it; never free it.
#[repr(C)]
pub struct Column {
    pub data: *const f64,
    pub len: usize,
}

/// A buffer the host allocated for the answer. Write into it; never free it.
#[repr(C)]
pub struct OutColumn {
    pub data: *mut f64,
    pub cap: usize,
}

#[no_mangle]
pub extern "C" fn drishti_abi_version() -> u32 {
    1
}

/// sum(value[i] * weight[i]); returns 0 on success.
#[no_mangle]
pub unsafe extern "C" fn drishti_compute_weighted_sum(
    value: Column,
    weight: Column,
    out: OutColumn,
) -> i32 {
    if value.len != weight.len || out.cap < 1 {
        return 2; // refused: the columns differ in length
    }
    let v = slice::from_raw_parts(value.data, value.len);
    let w = slice::from_raw_parts(weight.data, weight.len);
    let mut total = 0.0_f64;
    for i in 0..v.len() {          // a fixed order: the same bits on every run
        total += v[i] * w[i];
    }
    *out.data = total;
    0
}

/// The p-th percentile (0 < p < 1) of a P&L vector, by the nearest-rank rule.
#[no_mangle]
pub unsafe extern "C" fn drishti_compute_pnl_percentile(
    pnl: Column,
    p: f64,
    scratch: OutColumn,  // the host's work buffer of at least pnl.len
    out: OutColumn,
) -> i32 {
    if pnl.len == 0 || !(p > 0.0 && p < 1.0) || scratch.cap < pnl.len || out.cap < 1 {
        return 2;
    }
    let src = slice::from_raw_parts(pnl.data, pnl.len);
    let work = slice::from_raw_parts_mut(scratch.data, pnl.len);
    work.copy_from_slice(src);
    work.sort_by(|a, b| a.total_cmp(b));
    let rank = ((p * pnl.len as f64).ceil() as usize).max(1) - 1;
    *out.data = work[rank];
    0
}
```

On the Java side the server would bind each function by name with `Linker.nativeLinker().downcallHandle(...)` and pass the address and length of the memory segments it owns. An author does not
write that code: the descriptor tells the server which function an engine calls and how its inputs map to arguments.

## 5. Declaring it

*Intended, not implemented.* A module would declare its native library in `module.yaml` next to the other engine declarations, and each engine would keep the same descriptor an engine of any
language has (inputs by contract, parameters, typed output columns, limits):

```yaml
# ILLUSTRATIVE: no such key exists today
engines:
  native:
    - library: weighted_sum            # the file name without prefix or suffix
      abi: 1
      engines: [ weighted-sum ]
```

Everything else (kinds, contracts, lake tables, command words, pages, documents) stays exactly as in the [Module Developer Guide](MODULE_DEVELOPER_GUIDE.md).

## 6. Packing and platforms

The intended package holds **one library per platform** the module supports, under a folder named for the operating system and architecture, and the server loads the one that matches the node:

```
native/
  linux-x86_64/libweighted_sum.so
  windows-x86_64/weighted_sum.dll
  macos-aarch64/libweighted_sum.dylib
```

The package's hash list covers each library, and the conformance checks would refuse a module whose library is missing for a platform it declares, whose ABI version the server does not
support, or that ships anything but a library (no executable, no script). Building is the author's: `cargo build --release --target <triple>` per platform, then the module is packed as any other.
Libraries are loaded only from the verified, unpacked package, never from a path the request supplies.

## 7. Testing

The intended tests follow the other languages:

- **Rust unit tests** (`cargo test`) for the maths, with the arithmetic in a comment: the weighted sum of `[1, 2, 3]` by `[0.5, 0.25, 0.25]` is `1.75`; the 0.95 nearest-rank percentile of twenty values is the 19th smallest.
- **The engine kit** with hand-worked YAML cases, as for [Java](JAVA_MODULE_DEVELOPER_GUIDE.md#7-test-with-the-kit) engines and [Python](PYTHON_MODULE_DEVELOPER_GUIDE.md#10-tests) engines, run against the packaged module so the native library is called as the server calls it.
- **A parity test** that runs the same cases through a reference implementation in Python or Java and requires equal answers. Keep a reference implementation: it is also your fallback.

## 8. Python, Java or Rust

| | Python | Java | Rust (planned) |
|---|---|---|---|
| Write it for | maths, parameters, readable formulas, quick iteration | the full engine contract: sessions, incremental changes, partitions, explanations | a hot path measured to be too slow |
| Runs | a supervised worker process | in the server's JVM | in the server's process, as a native library |
| Data crosses as | Arrow files | the host's column views | host-owned memory, zero-copy |
| Needs on the node | Python and your libraries | nothing | nothing; one library per platform |
| Today | available | available | not available |

Start in Python or Java. **Measure.** Move only the inner loop to Rust when the measurement says so, and keep the engine, its descriptor and its tests where they are.

## 9. How to prepare

- Keep the maths of your module **pure**: functions of arrays and numbers with no I/O, as the [Python guide](PYTHON_MODULE_DEVELOPER_GUIDE.md#3-the-python-package) recommends. A pure function ports to Rust unchanged in shape.
- Write **hand-worked tests** and kit cases now; they will judge the Rust version.
- Keep results **deterministic**: fixed order of summation, no hidden state.
- Do not build an executable or a service for a hot path; wait for the native library route.
