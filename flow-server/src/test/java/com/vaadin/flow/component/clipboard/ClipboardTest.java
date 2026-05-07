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

    // PasteState dispatch ordering — files always arrive before setTextData
    // in production because the JS awaits all uploads before invoking the
    // return channel; the reverse order is also exercised for resilience.

    @Test
    public void pasteState_filesBeforeText_dispatchesAfterTextDataArrives() {
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState(received::set);

        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));
        Assert.assertNull("Should wait for text data", received.get());

        state.setTextData("text", "<b>text</b>", 2);

        Assert.assertNotNull("Should dispatch once text data arrives",
                received.get());
        Assert.assertEquals(2, received.get().getFiles().size());
        Assert.assertEquals("text", received.get().getText());
        Assert.assertEquals("<b>text</b>", received.get().getHtml());
    }

    @Test
    public void pasteState_textBeforeFiles_dispatchesAfterFilesArrive() {
        AtomicReference<ClipboardEvent> received = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState(received::set);

        state.setTextData("text", null, 2);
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
        Clipboard.PasteState state = new Clipboard.PasteState(received::set);

        state.setTextData("text", null, 0);

        Assert.assertNotNull(received.get());
        Assert.assertEquals("paste", received.get().getType());
        Assert.assertEquals("text", received.get().getText());
        Assert.assertTrue(received.get().getFiles().isEmpty());
    }

    @Test
    public void pasteState_secondPaste_dispatchesIndependently() {
        AtomicReference<ClipboardEvent> last = new AtomicReference<>();
        Clipboard.PasteState state = new Clipboard.PasteState(last::set);

        state.addFile(
                new ClipboardFile("a.png", "image/png", 10, new byte[10]));
        state.setTextData("first", null, 1);
        Assert.assertEquals("first", last.get().getText());
        Assert.assertEquals(1, last.get().getFiles().size());

        state.addFile(
                new ClipboardFile("b.png", "image/png", 20, new byte[20]));
        state.setTextData("second", null, 1);
        Assert.assertEquals("second", last.get().getText());
        Assert.assertEquals(1, last.get().getFiles().size());
    }

    private boolean anyInvocationContains(String fragment) {
        List<PendingJavaScriptInvocation> invocations = ui
                .dumpPendingJsInvocations();
        return invocations.stream().anyMatch(
                inv -> inv.getInvocation().getExpression().contains(fragment));
    }
}
