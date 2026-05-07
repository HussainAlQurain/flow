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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.dom.DomListenerRegistration;
import com.vaadin.flow.dom.Element;
import com.vaadin.flow.function.SerializableConsumer;
import com.vaadin.flow.internal.nodefeature.ReturnChannelMap;
import com.vaadin.flow.internal.nodefeature.ReturnChannelRegistration;
import com.vaadin.flow.server.Command;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.signals.Signal;

/**
 * Facade for the browser's asynchronous Clipboard API. Obtain via
 * {@link UI#getClipboard()}.
 * <p>
 * <b>Two categories of operations:</b>
 * <ul>
 * <li><b>Click-to-copy</b> — {@link #copyOnClick(Component, String)} and its
 * overloads install a click handler that performs the clipboard write directly
 * in the browser event handler. This satisfies the user-gesture requirement
 * enforced by all major browsers and works without a server round-trip.</li>
 * <li><b>Paste / copy / cut listeners</b> — {@link #addPasteListener},
 * {@link #addCopyListener} and {@link #addCutListener} forward DOM clipboard
 * events from a target component to the server. Pasted files are uploaded via
 * the standard Flow upload path.</li>
 * </ul>
 * <b>Availability check:</b>
 * <ul>
 * <li>{@link #availabilitySignal()} — reactive signal of whether the Clipboard
 * API is exposed and usable in the current page context. Subscribe with
 * {@code Signal.effect(owner, ...)} to react to changes, or call
 * {@code availabilitySignal().peek()} for a snapshot.</li>
 * </ul>
 *
 * <p>
 * <b>Click-to-copy example:</b>
 *
 * <pre>
 * Button copy = new Button("Copy link");
 * UI.getCurrent().getClipboard().copyOnClick(copy,
 *         "https://example.com/share/abc123");
 * </pre>
 *
 * <p>
 * <b>Paste-listener example:</b>
 *
 * <pre>
 * UI.getCurrent().getClipboard().addPasteListener(textArea, event -&gt; {
 *     if (event.hasHtml()) {
 *         editor.setHtmlContent(sanitize(event.getHtml()));
 *     } else if (event.hasText()) {
 *         editor.setTextContent(event.getText());
 *     }
 *     for (ClipboardFile file : event.getFiles()) {
 *         saveAttachment(file.getName(), file.getMimeType(), file.getData());
 *     }
 * });
 * </pre>
 *
 * <p>
 * <b>Availability example:</b>
 *
 * <pre>
 * Clipboard clipboard = UI.getCurrent().getClipboard();
 * Signal.effect(this, () -&gt; {
 *     boolean usable = clipboard.availabilitySignal()
 *             .get() == ClipboardAvailability.AVAILABLE;
 *     copyButton.setVisible(usable);
 * });
 * </pre>
 */
public class Clipboard implements Serializable {

    private static final Logger LOGGER = LoggerFactory
            .getLogger(Clipboard.class);

    private final UI ui;
    private final Signal<ClipboardAvailability> availabilityReadOnly;

    private record AvailabilityDetail(
            @Nullable String availability) implements Serializable {
    }

    /**
     * Creates a new Clipboard facade bound to the given UI.
     * <p>
     * Framework-only. Application code obtains the instance via
     * {@link UI#getClipboard()} and should not instantiate this class directly
     * — attempting to create a second instance for a UI that already has one
     * throws.
     *
     * @param ui
     *            the UI this facade belongs to
     * @throws IllegalStateException
     *             if the UI already has a Clipboard facade
     */
    public Clipboard(UI ui) {
        if (ui.getClipboard() != null) {
            throw new IllegalStateException(
                    "A Clipboard facade has already been created for this "
                            + "UI. Use UI.getClipboard() to obtain it.");
        }
        this.ui = ui;
        this.availabilityReadOnly = ui.getInternals()
                .getClipboardAvailabilitySignal().asReadonly();
        // Listen for runtime availability transitions. The current client
        // never emits this event (clipboard availability is static for the
        // page lifetime under the current scope), but the wiring is in place
        // so future permission-state tracking can hook in without API
        // changes. Listeners on the UI element are released when the UI is
        // disposed, so no explicit cleanup is needed.
        ui.getElement()
                .addEventListener("vaadin-clipboard-availability-change",
                        e -> updateAvailability(
                                e.getEventDetail(AvailabilityDetail.class)
                                        .availability()))
                .addEventDetail().allowInert();
    }

    private void updateAvailability(@Nullable String value) {
        if (value == null) {
            return;
        }
        try {
            ui.getInternals().setClipboardAvailability(
                    ClipboardAvailability.valueOf(value));
        } catch (IllegalArgumentException ignored) {
            // unknown enum value — ignore, leave the previous value alone
        }
    }

    /**
     * Returns a read-only signal holding the current Clipboard API
     * availability.
     * <p>
     * Subscribe with {@code Signal.effect(owner, ...)} to react to changes
     * (e.g. to hide a copy button when the page is loaded over plain HTTP). For
     * a snapshot read, call {@code availabilitySignal().peek()}.
     * <p>
     * The signal starts as {@link ClipboardAvailability#UNKNOWN UNKNOWN},
     * transitions to the value reported during the initial client bootstrap,
     * and updates on subsequent {@code vaadin-clipboard-availability-change}
     * events from the client.
     *
     * @return the availability signal
     */
    public Signal<ClipboardAvailability> availabilitySignal() {
        return availabilityReadOnly;
    }

    // --- Click-to-copy ------------------------------------------------------

    /**
     * Installs a client-side click handler on {@code trigger} that copies
     * {@code text} to the clipboard. The copy executes inside the click handler
     * so the browser's user-gesture check is satisfied in all supported
     * browsers.
     * <p>
     * The text can be updated later via {@link ClipboardCopy#setValue(String)}
     * without a server round-trip on click. To remove the handler, call
     * {@link ClipboardCopy#remove()}.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param text
     *            the text to copy; {@code null} is treated as an empty string
     * @return a handle for updating the value or removing the handler
     */
    public ClipboardCopy copyOnClick(Component trigger, String text) {
        Objects.requireNonNull(trigger, "Trigger component must not be null");
        Element element = trigger.getElement();
        element.setProperty(ClipboardCopy.CLIPBOARD_TEXT_PROPERTY,
                text != null ? text : "");
        element.executeJs("window.Vaadin.Flow.clipboard.setupCopyOnClick(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyOnClick failed: {}",
                        err));
        Registration cleanup = Registration.once(() -> element
                .executeJs(
                        "window.Vaadin.Flow.clipboard.cleanupCopyOnClick(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.cleanupCopyOnClick failed: {}",
                        err)));
        return new ClipboardCopy(element, cleanup);
    }

    /**
     * Like {@link #copyOnClick(Component, String)} but with server-side
     * callbacks invoked when the browser reports success or failure of the
     * clipboard write.
     * <p>
     * The success callback fires after the browser resolves the
     * {@code navigator.clipboard.writeText} promise; the error callback fires
     * if the promise rejects (e.g. the user denied permission or the document
     * is not focused).
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param text
     *            the text to copy; {@code null} is treated as an empty string
     * @param onSuccess
     *            invoked on the UI thread when the write succeeds, or
     *            {@code null} for no-op
     * @param onError
     *            invoked on the UI thread when the write fails, or {@code null}
     *            for no-op
     * @return a handle for updating the value or removing the handler
     */
    public ClipboardCopy copyOnClick(Component trigger, String text,
            @Nullable Command onSuccess, @Nullable Command onError) {
        Objects.requireNonNull(trigger, "Trigger component must not be null");
        Element element = trigger.getElement();
        element.setProperty(ClipboardCopy.CLIPBOARD_TEXT_PROPERTY,
                text != null ? text : "");
        ReturnChannelRegistration successChannel = element.getNode()
                .getFeature(ReturnChannelMap.class).registerChannel(args -> {
                    if (onSuccess != null) {
                        onSuccess.execute();
                    }
                });
        ReturnChannelRegistration errorChannel = element.getNode()
                .getFeature(ReturnChannelMap.class).registerChannel(args -> {
                    if (onError != null) {
                        onError.execute();
                    }
                });
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupCopyOnClickWithCallbacks(this, $0, $1)",
                successChannel, errorChannel).then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyOnClickWithCallbacks failed: {}",
                        err));
        Registration cleanup = Registration.once(() -> {
            successChannel.remove();
            errorChannel.remove();
            element.executeJs(
                    "window.Vaadin.Flow.clipboard.cleanupCopyOnClick(this)")
                    .then(ignored -> {
                    }, err -> LOGGER.debug(
                            "Client-side clipboard.cleanupCopyOnClick failed: {}",
                            err));
        });
        return new ClipboardCopy(element, cleanup);
    }

    /**
     * Installs a click handler on {@code trigger} that copies the current value
     * of {@code source} on each click. The value is read live from the source
     * element on the client side: the {@code value} property is used if present
     * (input / textarea / Vaadin field components), otherwise
     * {@code textContent}.
     * <p>
     * Use this to wire a "copy" button next to a text field — clicks always
     * copy the field's current value without a server round-trip.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param source
     *            the component whose value to copy, not {@code null}
     * @return a handle for removing the handler
     */
    public ClipboardCopy copyOnClick(Component trigger, Component source) {
        Objects.requireNonNull(trigger, "Trigger component must not be null");
        Objects.requireNonNull(source, "Source component must not be null");
        Element element = trigger.getElement();
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupCopyOnClickFromSource(this, $0)",
                source.getElement()).then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyOnClickFromSource failed: {}",
                        err));
        Registration cleanup = Registration.once(() -> element
                .executeJs(
                        "window.Vaadin.Flow.clipboard.cleanupCopyOnClick(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.cleanupCopyOnClick failed: {}",
                        err)));
        return new ClipboardCopy(element, cleanup);
    }

    /**
     * Installs a click handler on {@code trigger} that copies the image
     * referenced by {@code imageSource} to the clipboard. The image's
     * {@code src} attribute is fetched on the client side and written to the
     * clipboard as the original blob's MIME type.
     * <p>
     * If the source's blob type is not one the browser accepts on the clipboard
     * (currently only {@code image/png} on most browsers), the write may fail;
     * subscribe to availability if you need to gate the control. The image must
     * be reachable from the browser's same-origin policy or served with a CORS
     * header that permits the page's origin — otherwise the {@code fetch} will
     * fail.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param imageSource
     *            the component carrying the image {@code src} (typically an
     *            {@code <img>}), not {@code null}
     * @return a handle for removing the handler
     */
    public ClipboardCopy copyImageOnClick(Component trigger,
            Component imageSource) {
        Objects.requireNonNull(trigger, "Trigger component must not be null");
        Objects.requireNonNull(imageSource,
                "Image source component must not be null");
        Element element = trigger.getElement();
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupCopyImageOnClick(this, $0)",
                imageSource.getElement()).then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyImageOnClick failed: {}",
                        err));
        Registration cleanup = Registration.once(() -> element
                .executeJs(
                        "window.Vaadin.Flow.clipboard.cleanupCopyOnClick(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.cleanupCopyOnClick failed: {}",
                        err)));
        return new ClipboardCopy(element, cleanup);
    }

    // --- Paste / copy / cut listeners --------------------------------------

    /**
     * Adds a paste listener to {@code target}. The browser's native paste event
     * on the target is forwarded to the server with text, HTML and any pasted
     * files. Files are uploaded via the standard Flow upload path and exposed
     * as {@link ClipboardFile} instances on the event.
     * <p>
     * Multiple paste events on the same target are dispatched independently and
     * in order: each call to the listener corresponds to exactly one browser
     * paste.
     *
     * @param target
     *            the component to attach the paste handler to, not {@code null}
     * @param listener
     *            invoked on the UI thread when the user pastes into the target,
     *            not {@code null}
     * @return a registration for removing the listener
     */
    public Registration addPasteListener(Component target,
            SerializableConsumer<ClipboardEvent> listener) {
        Objects.requireNonNull(target, "Target component must not be null");
        Objects.requireNonNull(listener, "Listener must not be null");
        Element element = target.getElement();
        PasteState pasteState = new PasteState(listener);
        element.setAttribute("__clipboard-paste-upload",
                UploadHandler.inMemory((UploadMetadata metadata,
                        byte[] data) -> pasteState.addFile(new ClipboardFile(
                                metadata.fileName(), metadata.contentType(),
                                metadata.contentLength(), data))));
        ReturnChannelRegistration channel = element.getNode()
                .getFeature(ReturnChannelMap.class).registerChannel(args -> {
                    String text = textOrNull(args, 0);
                    String html = textOrNull(args, 1);
                    int fileCount = args.get(2).asInt();
                    pasteState.setTextData(text, html, fileCount);
                });
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupPasteListener(this, $0)",
                channel).then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupPasteListener failed: {}",
                        err));
        return Registration.once(() -> {
            channel.remove();
            element.removeAttribute("__clipboard-paste-upload");
            element.executeJs(
                    "window.Vaadin.Flow.clipboard.cleanupPasteListener(this)")
                    .then(ignored -> {
                    }, err -> LOGGER.debug(
                            "Client-side clipboard.cleanupPasteListener failed: {}",
                            err));
        });
    }

    private static @Nullable String textOrNull(JsonNode args, int index) {
        JsonNode node = args.get(index);
        return node == null || node.isNull() ? null : node.asText();
    }

    /**
     * Adds a copy listener to {@code target}. The browser's native copy event
     * on the target is forwarded to the server with the text and HTML being
     * copied. Useful for analytics or for triggering side effects (e.g.
     * incrementing a "copies" counter).
     *
     * @param target
     *            the component to attach the copy handler to, not {@code null}
     * @param listener
     *            invoked on the UI thread when the user copies from the target,
     *            not {@code null}
     * @return a registration for removing the listener
     */
    public Registration addCopyListener(Component target,
            SerializableConsumer<ClipboardEvent> listener) {
        return addClipboardEventListener(target, ClipboardEvent.COPY, listener);
    }

    /**
     * Adds a cut listener to {@code target}. The browser's native cut event on
     * the target is forwarded to the server with the text and HTML being cut.
     *
     * @param target
     *            the component to attach the cut handler to, not {@code null}
     * @param listener
     *            invoked on the UI thread when the user cuts from the target,
     *            not {@code null}
     * @return a registration for removing the listener
     */
    public Registration addCutListener(Component target,
            SerializableConsumer<ClipboardEvent> listener) {
        return addClipboardEventListener(target, ClipboardEvent.CUT, listener);
    }

    private static Registration addClipboardEventListener(Component target,
            String eventType, SerializableConsumer<ClipboardEvent> listener) {
        Objects.requireNonNull(target, "Target component must not be null");
        Objects.requireNonNull(listener, "Listener must not be null");
        Element element = target.getElement();
        DomListenerRegistration reg = element.addEventListener(eventType,
                domEvent -> {
                    JsonNode data = domEvent.getEventData();
                    String textKey = "event.clipboardData.getData('text/plain')";
                    String htmlKey = "event.clipboardData.getData('text/html')";
                    String text = data.has(textKey)
                            && !data.get(textKey).isNull()
                                    ? data.get(textKey).asText()
                                    : null;
                    String html = data.has(htmlKey)
                            && !data.get(htmlKey).isNull()
                                    ? data.get(htmlKey).asText()
                                    : null;
                    listener.accept(new ClipboardEvent(eventType, text, html,
                            List.of()));
                });
        reg.addEventData("event.clipboardData.getData('text/plain')");
        reg.addEventData("event.clipboardData.getData('text/html')");
        return reg;
    }

    /**
     * Coordinates the asynchronous arrival of text/HTML metadata and uploaded
     * file bytes for a single paste event, then resets so the next paste can
     * re-use the same state.
     * <p>
     * The browser-side flow uploads each pasted file via {@code fetch} and only
     * afterwards invokes the return channel with text + file count, so files
     * normally arrive on the server first and {@code setTextData} triggers the
     * dispatch. The reverse order is also handled correctly — the dispatch
     * fires whenever the running file count reaches the announced count.
     */
    static final class PasteState implements Serializable {
        private final SerializableConsumer<ClipboardEvent> listener;
        private @Nullable String text;
        private @Nullable String html;
        private int expectedFileCount = -1;
        private final List<ClipboardFile> files = new ArrayList<>();

        PasteState(SerializableConsumer<ClipboardEvent> listener) {
            this.listener = listener;
        }

        synchronized void setTextData(@Nullable String text,
                @Nullable String html, int fileCount) {
            this.text = text;
            this.html = html;
            this.expectedFileCount = fileCount;
            tryDispatch();
        }

        synchronized void addFile(ClipboardFile file) {
            files.add(file);
            tryDispatch();
        }

        private void tryDispatch() {
            if (expectedFileCount < 0 || files.size() < expectedFileCount) {
                return;
            }
            String dispatchText = text;
            String dispatchHtml = html;
            List<ClipboardFile> dispatchFiles = new ArrayList<>(files);
            text = null;
            html = null;
            expectedFileCount = -1;
            files.clear();
            listener.accept(new ClipboardEvent(ClipboardEvent.PASTE,
                    dispatchText, dispatchHtml, dispatchFiles));
        }
    }
}
