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

import java.util.List;

import org.junit.Assert;
import org.junit.Test;

public class ClipboardEventTest {

    @Test
    public void hasText_emptyOrNull_isFalse() {
        ClipboardEvent empty = new ClipboardEvent(ClipboardEvent.PASTE, "",
                null, List.of());
        ClipboardEvent nullText = new ClipboardEvent(ClipboardEvent.PASTE, null,
                null, List.of());
        Assert.assertFalse(empty.hasText());
        Assert.assertFalse(nullText.hasText());
    }

    @Test
    public void hasHtml_emptyOrNull_isFalse() {
        ClipboardEvent empty = new ClipboardEvent(ClipboardEvent.PASTE, null,
                "", List.of());
        ClipboardEvent nullHtml = new ClipboardEvent(ClipboardEvent.PASTE, null,
                null, List.of());
        Assert.assertFalse(empty.hasHtml());
        Assert.assertFalse(nullHtml.hasHtml());
    }

    @Test
    public void getFiles_isUnmodifiable() {
        ClipboardFile file = new ClipboardFile("a", "text/plain", 1,
                new byte[1]);
        ClipboardEvent event = new ClipboardEvent(ClipboardEvent.PASTE, null,
                null, List.of(file));
        Assert.assertEquals(1, event.getFiles().size());
        try {
            event.getFiles()
                    .add(new ClipboardFile("b", "text/plain", 1, new byte[1]));
            Assert.fail("Files list must be unmodifiable");
        } catch (UnsupportedOperationException expected) {
        }
    }
}
