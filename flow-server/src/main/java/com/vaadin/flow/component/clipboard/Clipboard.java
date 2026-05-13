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
 * Browser clipboard API for Flow applications. Two categories of operations:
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
 * Use {@link #availabilityHintSignal()} to detect whether the API is usable in
 * the current page context — typically to hide clipboard controls on pages
 * served over plain HTTP.
 *
 * <p>
 * <b>Click-to-copy example:</b>
 *
 * <pre>
 * Button copy = new Button("Copy link");
 * Clipboard.copyOnClick(copy, "https://example.com/share/abc123");
 * </pre>
 *
 * <p>
 * <b>Paste-listener example:</b>
 *
 * <pre>
 * Clipboard.addPasteListener(textArea, event -&gt; {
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
 * Signal.effect(this, () -&gt; {
 *     boolean usable = Clipboard.availabilityHintSignal()
 *             .get() == ClipboardAvailability.AVAILABLE;
 *     copyButton.setVisible(usable);
 * });
 * </pre>
 */
public final class Clipboard implements Serializable {

    private static final Logger LOGGER = LoggerFactory
            .getLogger(Clipboard.class);

    private Clipboard() {
        // utility class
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
     * @throws NullPointerException
     *             if {@code trigger} is {@code null}
     */
    public static ClipboardCopy copyOnClick(Component trigger, String text) {
        Objects.requireNonNull(trigger, "trigger must not be null");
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
     * @throws NullPointerException
     *             if {@code trigger} is {@code null}
     */
    public static ClipboardCopy copyOnClick(Component trigger, String text,
            @Nullable Command onSuccess, @Nullable Command onError) {
        Objects.requireNonNull(trigger, "trigger must not be null");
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
     * @throws NullPointerException
     *             if {@code trigger} or {@code source} is {@code null}
     */
    public static ClipboardCopy copyOnClick(Component trigger,
            Component source) {
        Objects.requireNonNull(trigger, "trigger must not be null");
        Objects.requireNonNull(source, "source must not be null");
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
     * Like {@link #copyOnClick(Component, Component)} but with server-side
     * callbacks invoked when the browser reports success or failure of the
     * clipboard write. The source's value is still read live on each click —
     * only the success / error notification is added.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param source
     *            the component whose value to copy, not {@code null}
     * @param onSuccess
     *            invoked on the UI thread when the write succeeds, or
     *            {@code null} for no-op
     * @param onError
     *            invoked on the UI thread when the write fails, or {@code null}
     *            for no-op
     * @return a handle for removing the handler
     * @throws NullPointerException
     *             if {@code trigger} or {@code source} is {@code null}
     */
    public static ClipboardCopy copyOnClick(Component trigger, Component source,
            @Nullable Command onSuccess, @Nullable Command onError) {
        Objects.requireNonNull(trigger, "trigger must not be null");
        Objects.requireNonNull(source, "source must not be null");
        Element element = trigger.getElement();
        ReturnChannelRegistration successChannel = registerCallback(element,
                onSuccess);
        ReturnChannelRegistration errorChannel = registerCallback(element,
                onError);
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupCopyOnClickFromSourceWithCallbacks(this, $0, $1, $2)",
                source.getElement(), successChannel, errorChannel)
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyOnClickFromSourceWithCallbacks failed: {}",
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

    private static ReturnChannelRegistration registerCallback(Element element,
            @Nullable Command callback) {
        return element.getNode().getFeature(ReturnChannelMap.class)
                .registerChannel(args -> {
                    if (callback != null) {
                        callback.execute();
                    }
                });
    }

    /**
     * Installs a click handler on {@code trigger} that copies the image
     * referenced by {@code imageSource} to the clipboard. The image is drawn to
     * a canvas on the client side and written to the clipboard as
     * {@code image/png} — the only format every browser's asynchronous
     * Clipboard API accepts on write. The source can therefore be any
     * rasterizable format ({@code image/png}, {@code image/jpeg},
     * {@code image/svg+xml}, ...) as long as it has intrinsic dimensions.
     * <p>
     * For cross-origin images, the {@code <img>} must have been loaded with
     * {@code crossorigin="anonymous"} and the server must respond with the
     * appropriate CORS headers — otherwise the canvas is tainted and the write
     * fails. Same-origin images and {@code data:} URLs always work.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param imageSource
     *            the component carrying the image {@code src} (typically an
     *            {@code <img>}), not {@code null}
     * @return a handle for removing the handler
     * @throws NullPointerException
     *             if {@code trigger} or {@code imageSource} is {@code null}
     */
    public static ClipboardCopy copyImageOnClick(Component trigger,
            Component imageSource) {
        Objects.requireNonNull(trigger, "trigger must not be null");
        Objects.requireNonNull(imageSource, "imageSource must not be null");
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

    /**
     * Like {@link #copyImageOnClick(Component, Component)} but with server-side
     * callbacks invoked when the browser reports success or failure of the
     * clipboard write. The error callback fires for any step in the pipeline
     * (canvas conversion, PNG encoding, clipboard write) — the failure is not
     * distinguished by stage.
     *
     * @param trigger
     *            the component whose clicks trigger the copy, not {@code null}
     * @param imageSource
     *            the component carrying the image {@code src}, not {@code null}
     * @param onSuccess
     *            invoked on the UI thread when the write succeeds, or
     *            {@code null} for no-op
     * @param onError
     *            invoked on the UI thread when the write fails, or {@code null}
     *            for no-op
     * @return a handle for removing the handler
     * @throws NullPointerException
     *             if {@code trigger} or {@code imageSource} is {@code null}
     */
    public static ClipboardCopy copyImageOnClick(Component trigger,
            Component imageSource, @Nullable Command onSuccess,
            @Nullable Command onError) {
        Objects.requireNonNull(trigger, "trigger must not be null");
        Objects.requireNonNull(imageSource, "imageSource must not be null");
        Element element = trigger.getElement();
        ReturnChannelRegistration successChannel = registerCallback(element,
                onSuccess);
        ReturnChannelRegistration errorChannel = registerCallback(element,
                onError);
        element.executeJs(
                "window.Vaadin.Flow.clipboard.setupCopyImageOnClickWithCallbacks(this, $0, $1, $2)",
                imageSource.getElement(), successChannel, errorChannel)
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.setupCopyImageOnClickWithCallbacks failed: {}",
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

    // --- Paste / copy / cut listeners --------------------------------------

    private record PasteFileMeta(String name, String mimeType,
            long size) implements Serializable {
    }

    private record PasteStartDetail(@Nullable String text,
            @Nullable String html,
            List<PasteFileMeta> files) implements Serializable {
    }

    private record PasteFailedDetail(String name, String mimeType, long size,
            String reason) implements Serializable {
    }

    private record PasteCompleteDetail(@Nullable String text,
            @Nullable String html, int fileCount,
            int succeededCount) implements Serializable {
    }

    /**
     * Adds a paste listener to {@code target}. Each pasted file is buffered in
     * memory and exposed as a {@link ClipboardFile} on the resulting
     * {@link ClipboardEvent}. Suitable for small pastes; for larger ones use
     * {@link #addPasteListener(Component, UploadHandler, SerializableConsumer)}
     * with a streaming handler.
     * <p>
     * The listener fires once per paste, after every pasted file has been
     * uploaded (or has failed). Failures are reported via
     * {@link #addPasteFailedListener}; failed files do not appear in
     * {@link ClipboardEvent#getFiles()}.
     *
     * @param target
     *            the component to attach the paste handler to, not {@code null}
     * @param listener
     *            invoked on the UI thread when the user pastes into the target,
     *            not {@code null}
     * @return a registration for removing the listener
     * @throws NullPointerException
     *             if {@code target} or {@code listener} is {@code null}
     */
    public static Registration addPasteListener(Component target,
            SerializableConsumer<ClipboardEvent> listener) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
        Element element = target.getElement();
        PasteState pasteState = new PasteState();
        UploadHandler defaultHandler = UploadHandler
                .inMemory((UploadMetadata metadata,
                        byte[] data) -> pasteState.addFile(new ClipboardFile(
                                metadata.fileName(), metadata.contentType(),
                                metadata.contentLength(), data)));
        return registerPasteCompleteListener(target, defaultHandler, pasteState,
                listener);
    }

    /**
     * Adds a paste listener to {@code target} with a custom
     * {@link UploadHandler}. The handler receives every pasted file's bytes
     * directly — use this to stream large pastes to disk, enforce size limits,
     * or wire {@link com.vaadin.flow.server.streams.TransferProgressListener}
     * for fine-grained progress reporting.
     * <p>
     * Because the handler owns the file content, the {@link ClipboardEvent}
     * delivered to {@code listener} carries text and HTML only —
     * {@link ClipboardEvent#getFiles()} is always empty. The listener still
     * fires once per paste, after the handler has finished processing every
     * file (successful or failed).
     *
     * @param target
     *            the component to attach the paste handler to, not {@code null}
     * @param uploadHandler
     *            the upload handler that consumes pasted file bytes, not
     *            {@code null}
     * @param listener
     *            invoked on the UI thread when the user pastes into the target,
     *            not {@code null}
     * @return a registration for removing the listener
     * @throws NullPointerException
     *             if any argument is {@code null}
     */
    public static Registration addPasteListener(Component target,
            UploadHandler uploadHandler,
            SerializableConsumer<ClipboardEvent> listener) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(uploadHandler, "uploadHandler must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
        return registerPasteCompleteListener(target, uploadHandler, null,
                listener);
    }

    /**
     * Adds a listener that fires the moment the browser dispatches a paste
     * event on {@code target}, before any pasted file has been uploaded. The
     * event carries text, HTML, and metadata for each pasted file (name, MIME
     * type, size) but no bytes.
     * <p>
     * Use this hook to show a progress indicator at the start of a paste — pair
     * it with {@link #addPasteListener} (fires after uploads complete) and
     * {@link #addPasteFailedListener} (fires per failed file) to dismiss the
     * indicator on success or failure.
     *
     * @param target
     *            the component to attach the listener to, not {@code null}
     * @param listener
     *            invoked on the UI thread when a paste begins, not {@code null}
     * @return a registration for removing the listener
     * @throws NullPointerException
     *             if {@code target} or {@code listener} is {@code null}
     */
    public static Registration addPasteStartListener(Component target,
            SerializableConsumer<ClipboardPasteStartEvent> listener) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
        Element element = target.getElement();
        Registration handlerInstall = ensurePasteHandlerInstalled(element);
        DomListenerRegistration domReg = element
                .addEventListener("vaadin-clipboard-paste-start", domEvent -> {
                    PasteStartDetail detail = domEvent
                            .getEventDetail(PasteStartDetail.class);
                    listener.accept(new ClipboardPasteStartEvent(detail.text(),
                            detail.html(), toFileInfos(detail.files())));
                }).addEventDetail();
        return Registration.combine(domReg, handlerInstall);
    }

    /**
     * Adds a listener that fires when uploading a single pasted file fails on
     * the client. The remaining files in the same paste continue uploading; one
     * event is fired per failed file.
     *
     * @param target
     *            the component to attach the listener to, not {@code null}
     * @param listener
     *            invoked on the UI thread for each failed file, not
     *            {@code null}
     * @return a registration for removing the listener
     * @throws NullPointerException
     *             if {@code target} or {@code listener} is {@code null}
     */
    public static Registration addPasteFailedListener(Component target,
            SerializableConsumer<ClipboardPasteFailedEvent> listener) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
        Element element = target.getElement();
        Registration handlerInstall = ensurePasteHandlerInstalled(element);
        DomListenerRegistration domReg = element
                .addEventListener("vaadin-clipboard-paste-failed", domEvent -> {
                    PasteFailedDetail detail = domEvent
                            .getEventDetail(PasteFailedDetail.class);
                    listener.accept(new ClipboardPasteFailedEvent(
                            new ClipboardFileInfo(detail.name(),
                                    detail.mimeType(), detail.size()),
                            detail.reason()));
                }).addEventDetail();
        return Registration.combine(domReg, handlerInstall);
    }

    private static Registration registerPasteCompleteListener(Component target,
            UploadHandler uploadHandler, @Nullable PasteState pasteState,
            SerializableConsumer<ClipboardEvent> listener) {
        Element element = target.getElement();
        element.setAttribute("__clipboard-paste-upload", uploadHandler);
        Registration handlerInstall = ensurePasteHandlerInstalled(element);
        DomListenerRegistration domReg = element.addEventListener(
                "vaadin-clipboard-paste-complete", domEvent -> {
                    PasteCompleteDetail detail = domEvent
                            .getEventDetail(PasteCompleteDetail.class);
                    if (pasteState != null) {
                        pasteState.complete(detail.text(), detail.html(),
                                detail.succeededCount(), listener);
                    } else {
                        listener.accept(new ClipboardEvent(ClipboardEvent.PASTE,
                                detail.text(), detail.html(), List.of()));
                    }
                }).addEventDetail();
        return Registration.combine(domReg,
                () -> element.removeAttribute("__clipboard-paste-upload"),
                handlerInstall);
    }

    private static Registration ensurePasteHandlerInstalled(Element element) {
        element.executeJs(
                "window.Vaadin.Flow.clipboard.ensurePasteHandler(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.ensurePasteHandler failed: {}",
                        err));
        return Registration.once(() -> element.executeJs(
                "window.Vaadin.Flow.clipboard.releasePasteHandler(this)")
                .then(ignored -> {
                }, err -> LOGGER.debug(
                        "Client-side clipboard.releasePasteHandler failed: {}",
                        err)));
    }

    private static List<ClipboardFileInfo> toFileInfos(
            @Nullable List<PasteFileMeta> files) {
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        List<ClipboardFileInfo> result = new ArrayList<>(files.size());
        for (PasteFileMeta meta : files) {
            result.add(new ClipboardFileInfo(meta.name(), meta.mimeType(),
                    meta.size()));
        }
        return result;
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
     * @throws NullPointerException
     *             if {@code target} or {@code listener} is {@code null}
     */
    public static Registration addCopyListener(Component target,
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
     * @throws NullPointerException
     *             if {@code target} or {@code listener} is {@code null}
     */
    public static Registration addCutListener(Component target,
            SerializableConsumer<ClipboardEvent> listener) {
        return addClipboardEventListener(target, ClipboardEvent.CUT, listener);
    }

    private static Registration addClipboardEventListener(Component target,
            String eventType, SerializableConsumer<ClipboardEvent> listener) {
        Objects.requireNonNull(target, "target must not be null");
        Objects.requireNonNull(listener, "listener must not be null");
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

    // --- Availability ------------------------------------------------------

    /**
     * Returns a read-only signal hinting at whether the Clipboard API is usable
     * in the current UI's page context.
     * <p>
     * Subscribe with {@code Signal.effect(owner, ...)} to react to the
     * availability (e.g. to hide a copy button on insecure-context pages). For
     * a snapshot read, call {@code availabilityHintSignal().peek()}.
     * <p>
     * The signal starts as {@link ClipboardAvailability#UNKNOWN UNKNOWN} and
     * transitions to the value reported during the initial client bootstrap.
     * The value is best-effort and intended for pre-rendering decisions; for
     * authoritative results, attempt the operation and inspect the success or
     * error callback.
     *
     * @return the availability hint signal
     * @throws IllegalStateException
     *             if there is no current UI
     */
    public static Signal<ClipboardAvailability> availabilityHintSignal() {
        return availabilityHintSignal(UI.getCurrentOrThrow());
    }

    /**
     * Returns a read-only signal hinting at whether the Clipboard API is usable
     * in the given UI's page context. Same semantics as
     * {@link #availabilityHintSignal()}; use this overload from background
     * threads or anywhere {@link UI#getCurrent()} is unreliable.
     *
     * @param ui
     *            the UI to read the hint from, never {@code null}
     * @return the availability hint signal
     * @throws NullPointerException
     *             if {@code ui} is {@code null}
     */
    public static Signal<ClipboardAvailability> availabilityHintSignal(UI ui) {
        Objects.requireNonNull(ui, "ui must not be null");
        return ui.getInternals().getClipboardAvailabilitySignal().asReadonly();
    }

    /**
     * Accumulates uploaded file bytes for a single paste event and dispatches
     * the {@link ClipboardEvent} once the client signals completion. Used only
     * by the in-memory variant of {@code addPasteListener}; the
     * pluggable-handler variant skips this state entirely because the user's
     * handler owns the bytes.
     * <p>
     * The browser uploads each pasted file via {@code fetch} and only
     * afterwards dispatches the {@code vaadin-clipboard-paste-complete} DOM
     * event, so uploaded files normally arrive on the server before completion.
     * Either order is handled correctly — dispatch fires once the running file
     * count reaches the announced succeeded count.
     */
    static final class PasteState implements Serializable {
        private @Nullable String text;
        private @Nullable String html;
        private int expectedFileCount = -1;
        private @Nullable SerializableConsumer<ClipboardEvent> pendingListener;
        private final List<ClipboardFile> files = new ArrayList<>();

        synchronized void complete(@Nullable String text, @Nullable String html,
                int succeededCount,
                SerializableConsumer<ClipboardEvent> listener) {
            this.text = text;
            this.html = html;
            this.expectedFileCount = succeededCount;
            this.pendingListener = listener;
            tryDispatch();
        }

        synchronized void addFile(ClipboardFile file) {
            files.add(file);
            tryDispatch();
        }

        private void tryDispatch() {
            if (pendingListener == null || expectedFileCount < 0
                    || files.size() < expectedFileCount) {
                return;
            }
            String dispatchText = text;
            String dispatchHtml = html;
            List<ClipboardFile> dispatchFiles = new ArrayList<>(files);
            SerializableConsumer<ClipboardEvent> dispatchListener = pendingListener;
            text = null;
            html = null;
            expectedFileCount = -1;
            pendingListener = null;
            files.clear();
            dispatchListener.accept(new ClipboardEvent(ClipboardEvent.PASTE,
                    dispatchText, dispatchHtml, dispatchFiles));
        }
    }
}
