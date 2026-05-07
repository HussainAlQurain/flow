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
import java.util.concurrent.atomic.AtomicReference;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Tag;
import com.vaadin.flow.component.internal.PendingJavaScriptInvocation;
import com.vaadin.flow.shared.Registration;
import com.vaadin.tests.util.MockUI;

public class ClipboardTest {

    @Tag("button")
    private static class TestButton extends Component {
    }

    @Tag("input")
    private static class TestInput extends Component {
    }

    @Tag("img")
    private static class TestImage extends Component {
    }

    @Tag("div")
    private static class TestDiv extends Component {
    }

    private MockUI ui;

    @Before
    public void setUp() {
        ui = new MockUI();
    }

    @Test
    public void availabilityHintSignal_initial_isUnknown() {
        Assert.assertEquals(ClipboardAvailability.UNKNOWN,
                Clipboard.availabilityHintSignal().peek());
    }

    @Test
    public void availabilityHintSignal_reflectsInternalsUpdates() {
        ui.getInternals()
                .setClipboardAvailability(ClipboardAvailability.AVAILABLE);
        Assert.assertEquals(ClipboardAvailability.AVAILABLE,
                Clipboard.availabilityHintSignal().peek());

        ui.getInternals()
                .setClipboardAvailability(ClipboardAvailability.UNSUPPORTED);
        Assert.assertEquals(ClipboardAvailability.UNSUPPORTED,
                Clipboard.availabilityHintSignal().peek());
    }

    @Test
    public void availabilityHintSignal_explicitUi_returnsSameSignal() {
        Assert.assertEquals(ClipboardAvailability.UNKNOWN,
                Clipboard.availabilityHintSignal(ui).peek());
        ui.getInternals()
                .setClipboardAvailability(ClipboardAvailability.AVAILABLE);
        Assert.assertEquals(ClipboardAvailability.AVAILABLE,
                Clipboard.availabilityHintSignal(ui).peek());
    }

    @Test
    public void copyOnClick_setsPropertyAndCallsSetupJs() {
        TestButton button = new TestButton();
        ui.add(button);

        ClipboardCopy handle = Clipboard.copyOnClick(button, "hello");

        Assert.assertNotNull(handle);
        Assert.assertEquals("hello", button.getElement()
                .getProperty(ClipboardCopy.CLIPBOARD_TEXT_PROPERTY));
        Assert.assertTrue("Should call setupCopyOnClick",
                anyInvocationContains("clipboard.setupCopyOnClick"));
    }

    @Test
    public void copyOnClick_setValue_updatesProperty() {
        TestButton button = new TestButton();
        ui.add(button);
        ClipboardCopy handle = Clipboard.copyOnClick(button, "initial");
        handle.setValue("updated");
        Assert.assertEquals("updated", button.getElement()
                .getProperty(ClipboardCopy.CLIPBOARD_TEXT_PROPERTY));
    }

    @Test
    public void copyOnClick_remove_callsCleanupJs() {
        TestButton button = new TestButton();
        ui.add(button);
        ClipboardCopy handle = Clipboard.copyOnClick(button, "text");
        ui.dumpPendingJsInvocations();

        handle.remove();

        Assert.assertTrue("Should call cleanupCopyOnClick",
                anyInvocationContains("clipboard.cleanupCopyOnClick"));
    }

    @Test
    public void copyOnClickWithCallbacks_callsSetupWithCallbacksJs() {
        TestButton button = new TestButton();
        ui.add(button);
        Clipboard.copyOnClick(button, "text", () -> {
        }, () -> {
        });
        Assert.assertTrue("Should call setupCopyOnClickWithCallbacks",
                anyInvocationContains(
                        "clipboard.setupCopyOnClickWithCallbacks"));
    }

    @Test
    public void copyOnClickFromSource_callsSetupFromSourceJs() {
        TestButton button = new TestButton();
        TestInput source = new TestInput();
        ui.add(button);
        ui.add(source);

        Clipboard.copyOnClick(button, source);

        Assert.assertTrue("Should call setupCopyOnClickFromSource",
                anyInvocationContains("clipboard.setupCopyOnClickFromSource"));
    }

    @Test
    public void copyOnClickFromSourceWithCallbacks_callsSetupFromSourceWithCallbacksJs() {
        TestButton button = new TestButton();
        TestInput source = new TestInput();
        ui.add(button);
        ui.add(source);

        Clipboard.copyOnClick(button, source, () -> {
        }, () -> {
        });

        Assert.assertTrue("Should call setupCopyOnClickFromSourceWithCallbacks",
                anyInvocationContains(
                        "clipboard.setupCopyOnClickFromSourceWithCallbacks"));
    }

    @Test
    public void copyImageOnClick_callsSetupImageJs() {
        TestButton button = new TestButton();
        TestImage image = new TestImage();
        ui.add(button);
        ui.add(image);

        Clipboard.copyImageOnClick(button, image);

        Assert.assertTrue("Should call setupCopyImageOnClick",
                anyInvocationContains("clipboard.setupCopyImageOnClick"));
    }

    @Test
    public void copyImageOnClickWithCallbacks_callsSetupImageWithCallbacksJs() {
        TestButton button = new TestButton();
        TestImage image = new TestImage();
        ui.add(button);
        ui.add(image);

        Clipboard.copyImageOnClick(button, image, () -> {
        }, () -> {
        });

        Assert.assertTrue("Should call setupCopyImageOnClickWithCallbacks",
                anyInvocationContains(
                        "clipboard.setupCopyImageOnClickWithCallbacks"));
    }

    @Test
    public void addCopyListener_returnsNonNullRegistration() {
        TestDiv div = new TestDiv();
        ui.add(div);
        Registration reg = Clipboard.addCopyListener(div, e -> {
        });
        Assert.assertNotNull(reg);
    }

    @Test
    public void addCutListener_returnsNonNullRegistration() {
        TestDiv div = new TestDiv();
        ui.add(div);
        Registration reg = Clipboard.addCutListener(div, e -> {
        });
        Assert.assertNotNull(reg);
    }

    @Test
    public void addPasteStartListener_returnsNonNullRegistration() {
        TestDiv div = new TestDiv();
        ui.add(div);
        Registration reg = Clipboard.addPasteStartListener(div, e -> {
        });
        Assert.assertNotNull(reg);
        Assert.assertTrue("Should call ensurePasteHandler",
                anyInvocationContains("clipboard.ensurePasteHandler"));
    }

    @Test
    public void addPasteFailedListener_returnsNonNullRegistration() {
        TestDiv div = new TestDiv();
        ui.add(div);
        Registration reg = Clipboard.addPasteFailedListener(div, e -> {
        });
        Assert.assertNotNull(reg);
        Assert.assertTrue("Should call ensurePasteHandler",
                anyInvocationContains("clipboard.ensurePasteHandler"));
    }

    // PasteState coordination: the in-memory addPasteListener variant buffers
    // bytes via UploadHandler.inMemory and dispatches on paste-complete once
    // the running file count matches the announced succeeded count.

    @Test
    public void pasteState_filesBeforeComplete_dispatchesAfterCompleteArrives() {
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState();

        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));
        Assert.assertNull("Should wait for paste-complete", received.get());

        state.complete("text", "<b>text</b>", 2, received::set);

        Assert.assertNotNull(received.get());
        Assert.assertEquals(2, received.get().getFiles().size());
        Assert.assertEquals("text", received.get().getText());
        Assert.assertEquals("<b>text</b>", received.get().getHtml());
    }

    @Test
    public void pasteState_completeBeforeFiles_dispatchesAfterFilesArrive() {
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState();

        state.complete("text", null, 2, received::set);
        Assert.assertNull("Should wait for files", received.get());
        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        Assert.assertNull(received.get());
        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));

        Assert.assertNotNull(received.get());
        Assert.assertEquals(2, received.get().getFiles().size());
    }

    @Test
    public void pasteState_noFiles_dispatchesImmediately() {
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState();

        state.complete("text", null, 0, received::set);

        Assert.assertNotNull(received.get());
        Assert.assertEquals("paste", received.get().getType());
        Assert.assertEquals("text", received.get().getText());
        Assert.assertTrue(received.get().getFiles().isEmpty());
    }

    @Test
    public void pasteState_secondPaste_dispatchesIndependently() {
        AtomicReference<ClipboardEvent> last = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState();

        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        state.complete("first", null, 1, last::set);
        Assert.assertEquals("first", last.get().getText());
        Assert.assertEquals(1, last.get().getFiles().size());

        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));
        state.complete("second", null, 1, last::set);
        Assert.assertEquals("second", last.get().getText());
        Assert.assertEquals(1, last.get().getFiles().size());
    }

    @Test
    public void pasteState_failedFilesExcluded_dispatchesAtSucceededCount() {
        // 3 files were pasted; 2 succeeded, 1 failed. Only 2 ClipboardFiles
        // arrive on the server (failed files don't reach the upload handler).
        // Dispatch must fire at succeededCount = 2, not original count = 3.
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState();

        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));
        state.complete("text", null, 2, received::set);

        Assert.assertNotNull("Dispatch should fire on succeededCount match",
                received.get());
        Assert.assertEquals(2, received.get().getFiles().size());
    }

    private boolean anyInvocationContains(String fragment) {
        List<PendingJavaScriptInvocation> invocations = ui
                .dumpPendingJsInvocations();
        return invocations.stream().anyMatch(
                inv -> inv.getInvocation().getExpression().contains(fragment));
    }
}
