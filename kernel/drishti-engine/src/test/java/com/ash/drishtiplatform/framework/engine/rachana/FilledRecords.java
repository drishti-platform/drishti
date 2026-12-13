/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.framework.engine.rachana;

import com.ash.drishtiplatform.rachana.view.PanelData;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

/**
 * Builds a record through its canonical constructor with a non-default value for every component, by type (text, numbers, true, the first constant of an
 * enum, one-element lists and maps, records one level down and so on; a fixed {@code PanelData.Text} for the panel data interface). A test that copies such a
 * record and compares every component finds a member the copy drops, whatever member Rachana adds, with no edit here.
 */
final class FilledRecords {

    private static final int DEPTH = 3;

    private FilledRecords() {}

    /** A {@code type} with every component filled. */
    static <T extends Record> T of(Class<T> type) {
        return type.cast(record(type, 0));
    }

    private static Object record(Class<?> type, int depth) {
        try {
            RecordComponent[] cs = type.getRecordComponents();
            Class<?>[] types = new Class<?>[cs.length];
            Object[] args = new Object[cs.length];
            for (int i = 0; i < cs.length; i++) {
                types[i] = cs[i].getType();
                args[i] = value(cs[i].getType(), cs[i].getGenericType(), cs[i].getName(), depth);
            }
            Constructor<?> k = type.getDeclaredConstructor(types);
            k.setAccessible(true);
            return k.newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot fill " + type.getName() + ": " + e, e);
        }
    }

    private static Object value(Class<?> c, Type g, String name, int depth) {
        if (c == String.class) {
            return "v-" + name;
        }
        if (c == boolean.class || c == Boolean.class) {
            return true;
        }
        if (c == int.class || c == Integer.class) {
            return 7;
        }
        if (c == long.class || c == Long.class) {
            return 9L;
        }
        if (c == double.class || c == Double.class) {
            return 0.5;
        }
        if (c == Object.class) {
            return "o-" + name;
        }
        if (c.isEnum()) {
            return c.getEnumConstants()[0];
        }
        if (c == PanelData.class) {
            return new PanelData.Text("text");
        }
        if (c == List.class) {
            Object e = depth >= DEPTH ? null : value(raw(arg(g, 0)), arg(g, 0), name, depth + 1);
            return e == null ? List.of() : List.of(e);
        }
        if (c == Map.class) {
            Object k = depth >= DEPTH ? null : value(raw(arg(g, 0)), arg(g, 0), name + "-key", depth + 1);
            Object v = depth >= DEPTH ? null : value(raw(arg(g, 1)), arg(g, 1), name, depth + 1);
            return k == null || v == null ? Map.of() : Map.of(k, v);
        }
        if (c.isRecord()) {
            return depth >= DEPTH ? null : record(c, depth + 1);
        }
        throw new IllegalStateException("cannot fill the component " + name + " of type " + g.getTypeName());
    }

    private static Type arg(Type g, int i) {
        return g instanceof ParameterizedType p ? p.getActualTypeArguments()[i] : Object.class;
    }

    private static Class<?> raw(Type t) {
        if (t instanceof Class<?> c) {
            return c;
        }
        if (t instanceof ParameterizedType p) {
            return (Class<?>) p.getRawType();
        }
        if (t instanceof GenericArrayType) {
            throw new IllegalStateException("arrays are not filled: " + t);
        }
        return Object.class;
    }
}
