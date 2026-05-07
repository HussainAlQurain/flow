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
 * A file or image delivered by the browser as part of a paste event.
 * <p>
 * The byte array returned by {@link #getData()} is the file's content as
 * uploaded from the browser; it is owned by this object and not defensively
 * copied. Treat it as read-only.
 */
public final class ClipboardFile implements Serializable {

    private final String fileName;
    private final String contentType;
    private final long size;
    private final byte[] data;

    ClipboardFile(String fileName, String contentType, long size, byte[] data) {
        this.fileName = fileName;
        this.contentType = contentType;
        this.size = size;
        this.data = data;
    }

    /**
     * Returns the original file name reported by the browser. Pasted images
     * typically arrive as {@code image.png}.
     *
     * @return the file name
     */
    public String getName() {
        return fileName;
    }

    /**
     * Returns the MIME type reported by the browser, e.g. {@code image/png}.
     *
     * @return the MIME type
     */
    public String getMimeType() {
        return contentType;
    }

    /**
     * Returns the file size in bytes.
     *
     * @return the file size
     */
    public long getSize() {
        return size;
    }

    /**
     * Returns the raw file bytes. Owned by this object — do not modify.
     *
     * @return the file content
     */
    public byte[] getData() {
        return data;
    }
}
