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

/**
 * Metadata about a file attached to a paste event — name, MIME type, and size —
 * without the file content. Reported by the {@link ClipboardPasteStartEvent}
 * that fires before uploads begin and by {@link ClipboardPasteFailedEvent} that
 * fires when an upload fails.
 *
 * @param name
 *            the file name as reported by the browser; never {@code null} but
 *            may be empty for files without a name
 * @param mimeType
 *            the MIME type as reported by the browser; never {@code null} but
 *            may be empty if the browser did not provide one
 * @param size
 *            the file size in bytes, or {@code 0} if the browser did not report
 *            a size
 */
public record ClipboardFileInfo(String name, String mimeType,
        long size) implements Serializable {
}
