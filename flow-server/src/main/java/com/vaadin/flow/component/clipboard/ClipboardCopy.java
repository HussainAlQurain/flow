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

import java.io.Serializable;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.shared.Registration;

/**
 * Handle for a client-side click-to-copy registration created by
 * {@link Clipboard#copyOnClick(Component, String)} (and overloads).
 * <p>
 * Use {@link #setValue(String)} to push a new text value to the client without
 * re-installing the handler. Call {@link #remove()} to detach the click
 * handler when the trigger should no longer copy.
 */
public final class ClipboardCopy implements Registration, Serializable {

    static final String CLIPBOARD_TEXT_PROPERTY = "__clipboardText";

    private final Element triggerElement;
    private final Registration cleanupRegistration;

    ClipboardCopy(Element triggerElement, Registration cleanupRegistration) {
        this.triggerElement = triggerElement;
        this.cleanupRegistration = cleanupRegistration;
    }

    /**
     * Updates the text that will be copied when the trigger element is
     * clicked. The new value is synchronized to the client without a server
     * round-trip on click.
     * <p>
     * Only meaningful for handles returned by the {@code copyOnClick} string
     * overloads. For {@code copyOnClick(trigger, sourceComponent)} and
     * {@code copyImageOnClick}, the value is read live from the source on
     * each click and this setter has no effect.
     *
     * @param text
     *            the new text to copy; {@code null} is treated as an empty
     *            string
     */
    public void setValue(String text) {
        triggerElement.setProperty(CLIPBOARD_TEXT_PROPERTY,
                text != null ? text : "");
    }

    /**
     * Removes the client-side click handler and releases any return channels
     * registered for success/error callbacks. Idempotent.
     */
    @Override
    public void remove() {
        cleanupRegistration.remove();
    }
}
