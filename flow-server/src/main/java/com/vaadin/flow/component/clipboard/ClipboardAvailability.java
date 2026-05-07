/*
 * Copyright 2000-2026 Vaadin Ltd.
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */
package com.vaadin.flow.component.clipboard;

/**
 * Whether the browser exposes the asynchronous Clipboard API in the current
 * page context.
 * <p>
 * Returned by {@link Clipboard#availabilityHintSignal()}. Reading the value
 * does <b>not</b> trigger a permission prompt — it only reports whether
 * {@code navigator.clipboard} is exposed and the page is served in a context
 * where the API can be used.
 * <p>
 * Typical usage:
 * <ul>
 * <li>{@link #AVAILABLE} — show copy / paste controls; clipboard operations are
 * usable.</li>
 * <li>{@link #UNSUPPORTED} — hide clipboard controls; no user action will make
 * them work in this context (page served over plain HTTP, or embedded in an
 * iframe whose Permissions-Policy blocks {@code clipboard-write} /
 * {@code clipboard-read}).</li>
 * <li>{@link #UNKNOWN} — wait for the bootstrap handshake to complete; the
 * brief window between server attach and the first client report holds this
 * value.</li>
 * </ul>
 */
public enum ClipboardAvailability {

    /**
     * The Clipboard API is exposed and usable in the current page context.
     * Subsequent {@code copyOnClick} / paste-listener calls are expected to
     * succeed when invoked from a user gesture.
     */
    AVAILABLE,

    /**
     * The Clipboard API is unusable in the current page context — the page is
     * served over an insecure connection (plain HTTP rather than HTTPS or
     * {@code localhost}), embedded in an iframe whose Permissions-Policy blocks
     * {@code clipboard-write}, or the browser does not expose
     * {@code navigator.clipboard} at all. No user action can change this, so
     * applications should hide clipboard-related controls.
     */
    UNSUPPORTED,

    /**
     * No value has been reported by the browser yet. Used only as the initial
     * value of the signal before the first client handshake delivers the real
     * one. In normal request handling the signal is seeded before any user code
     * (UI initialization, {@code UIInitListener}, component attach) runs, so
     * this value is essentially never observed in practice; once a real value
     * has arrived, the signal never returns to {@code UNKNOWN}.
     */
    UNKNOWN
}
