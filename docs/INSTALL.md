<!--
  Project Drishti · Any data. Any domain. One grammar.
  Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved.
  PROPRIETARY AND CONFIDENTIAL. See the LICENSE file in the root of this repository.
-->

# Install Drishti 2027.1

The short path for one machine. The [deployment and QA guide](DEPLOYMENT_AND_QA_GUIDE.md) has every option and what you should see at each
step; the platform's `START_HERE` page for your operating system has the same steps with an IDE. To move an existing installation, use
[Upgrade from s16](UPGRADE.md) instead.

## You need

- Java 25 (a JDK).
- Python 3.13 that Drishti may add libraries to (a dedicated installation, or a virtual environment you made). Drishti installs nothing into it.
- 20 GB of free disk or more.
- From the [release page](https://github.com/drishti-platform/drishti-platform/releases): the source zip and the wheels zip for your system.

## Steps

1. Unzip the source zip into a new folder, and the wheels zip into a folder of its own.
2. Build, then give Python its libraries from the wheels folder, then check the machine:

   ```bash
   cd <platform folder>
   python3.13 build_all.py --skip-tests
   cd drishti/drishti-console
   python3.13 -m pip install --no-index --find-links <wheels folder> -r requirements.txt
   python3.13 -m pip install --no-index --find-links <wheels folder> -r ../config/compute/locks/python.lock
   cd ..
   python3.13 tools/drishti.py setup
   ```

   `setup` ends with **Drishti is ready**. A `[FAIL]` line says what is wrong and the command that fixes it.
3. To try it with the demo data:

   ```bash
   python3.13 tools/drishti.py lake demo --engine java
   python3.13 tools/drishti.py start all --demo
   python3.13 tools/drishti.py doctor --acceptance
   ```

   You should see `PASS`. Open `http://<host>:17480` and sign in as `drishti-dev-admin` / `drishti-dev-admin123`.
4. The demo profile has development secrets and a development account. Before anyone else uses the installation, work through the
   [production checklist](DEPLOYMENT_AND_QA_GUIDE.md#13-a-production-checklist-step-by-step): your own secrets, your own administrator,
   the development one removed. A production Linux server is described in the
   [operations guide](guides/OPERATIONS_GUIDE.md#production-deployment-linux).

Applications (Banking, Rūpaka, Genomics) are installed on top, each by the guide in its own repository.
