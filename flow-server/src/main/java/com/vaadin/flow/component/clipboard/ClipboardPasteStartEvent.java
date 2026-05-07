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
 * Fired by the server-side paste pipeline before any pasted file is uploaded.
 * Carries the text/HTML payload and metadata for each pasted file (name, MIME
 * type, size) but no bytes — file content is delivered later via the
 * {@code addPasteListener} flow once uploads complete.
 * <p>
 * Use this hook to show a progress indicator the moment the user pastes, before
 * the network round-trip for the file bytes finishes.
 */
public final class ClipboardPasteStartEvent implements Serializable {

    private final @Nullable String text;
    private final @Nullable String html;
    private final List<ClipboardFileInfo> files;

    ClipboardPasteStartEvent(@Nullable String text, @Nullable String html,
            List<ClipboardFileInfo> files) {
        this.text = text;
        this.html = html;
        this.files = Collections.unmodifiableList(files);
    }

    /**
     * Returns the plain-text payload, or {@code null} if the paste carried
     * none.
     *
     * @return the plain text, or {@code null}
     */
    public @Nullable String getText() {
        return text;
    }

    /**
     * Returns the HTML payload, or {@code null} if the paste carried none.
     *
     * @return the HTML, or {@code null}
     */
    public @Nullable String getHtml() {
        return html;
    }

    /**
     * Returns metadata for each pasted file in the order the browser reported
     * them. The list is empty for text-only pastes.
     *
     * @return an unmodifiable list of file metadata
     */
    public List<ClipboardFileInfo> getFiles() {
        return files;
    }
}
