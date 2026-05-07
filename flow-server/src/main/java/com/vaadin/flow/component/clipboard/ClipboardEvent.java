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
import java.util.Collections;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Payload delivered to listeners registered via
 * {@link Clipboard#addPasteListener}, {@link Clipboard#addCopyListener} or
 * {@link Clipboard#addCutListener}.
 * <p>
 * A paste event may carry plain text, HTML, files, or any combination. Copy and
 * cut events typically carry only text and HTML — files are paste-only on the
 * browser side.
 */
public final class ClipboardEvent implements Serializable {

    /** Event type identifier for paste events. */
    public static final String PASTE = "paste";
    /** Event type identifier for copy events. */
    public static final String COPY = "copy";
    /** Event type identifier for cut events. */
    public static final String CUT = "cut";

    private final String type;
    private final @Nullable String text;
    private final @Nullable String html;
    private final List<ClipboardFile> files;

    ClipboardEvent(String type, @Nullable String text, @Nullable String html,
            List<ClipboardFile> files) {
        this.type = type;
        this.text = text;
        this.html = html;
        this.files = Collections.unmodifiableList(files);
    }

    /**
     * Returns the event type — one of {@link #PASTE}, {@link #COPY},
     * {@link #CUT}.
     *
     * @return the event type
     */
    public String getType() {
        return type;
    }

    /**
     * Returns the plain-text payload, or {@code null} if the event carried
     * none.
     *
     * @return the plain text, or {@code null}
     */
    public @Nullable String getText() {
        return text;
    }

    /**
     * Returns the HTML payload, or {@code null} if the event carried none.
     * Useful when the user pastes rich text from a web page or word processor.
     *
     * @return the HTML, or {@code null}
     */
    public @Nullable String getHtml() {
        return html;
    }

    /**
     * Returns whether the event carried a non-empty plain-text payload.
     *
     * @return {@code true} if {@link #getText()} is non-null and non-empty
     */
    public boolean hasText() {
        return text != null && !text.isEmpty();
    }

    /**
     * Returns whether the event carried a non-empty HTML payload.
     *
     * @return {@code true} if {@link #getHtml()} is non-null and non-empty
     */
    public boolean hasHtml() {
        return html != null && !html.isEmpty();
    }

    /**
     * Returns whether the event carried at least one file.
     *
     * @return {@code true} if {@link #getFiles()} is non-empty
     */
    public boolean hasFiles() {
        return !files.isEmpty();
    }

    /**
     * Returns the files attached to this event. Empty for copy and cut events.
     *
     * @return an unmodifiable list of files, never {@code null}
     */
    public List<ClipboardFile> getFiles() {
        return files;
    }
}
