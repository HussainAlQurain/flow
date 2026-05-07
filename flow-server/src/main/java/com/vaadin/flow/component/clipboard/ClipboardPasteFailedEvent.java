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
 * Fired when uploading a single pasted file fails on the client — for example
 * because the network drops, the server returns a non-2xx status, or the upload
 * handler rejects the file. The remaining files in the same paste are still
 * uploaded; an event is fired per failed file.
 * <p>
 * Use this hook to dismiss progress indicators that
 * {@link ClipboardPasteStartEvent} armed and to surface the failure to the
 * user.
 *
 * @param file
 *            metadata for the file that failed to upload
 * @param reason
 *            a short description of the failure as reported by the browser
 *            (typically the {@link Error#toString()} of the failed
 *            {@code fetch} promise); never {@code null}, may be empty
 */
public record ClipboardPasteFailedEvent(ClipboardFileInfo file,
        String reason) implements Serializable {
}
