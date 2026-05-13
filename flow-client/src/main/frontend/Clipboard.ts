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

type VaadinClipboardAvailability = 'AVAILABLE' | 'UNSUPPORTED' | 'UNKNOWN';

// Per-element clipboard state. WeakMap means entries are released when the
// element is garbage-collected, so a navigation away from the view doesn't
// leak handlers if the server-side cleanup didn't fire (e.g. on a hard
// reload).
interface ClipboardElementState {
  clickHandler?: (e: MouseEvent) => void;
  pasteHandler?: (e: ClipboardEvent) => void | Promise<void>;
  pasteRefCount?: number;
  source?: HTMLElement;
  image?: HTMLElement;
}

const elementState = new WeakMap<HTMLElement, ClipboardElementState>();

function stateOf(element: HTMLElement): ClipboardElementState {
  let state = elementState.get(element);
  if (!state) {
    state = {};
    elementState.set(element, state);
  }
  return state;
}

// Removes any previously installed click handler before a new one is wired
// up. Required because the install entry-points are idempotent — calling
// setupCopyOnClick twice (e.g. after re-rendering the view) must not leave
// duplicate handlers.
function removeClickHandler(element: HTMLElement): void {
  const state = elementState.get(element);
  if (state?.clickHandler) {
    element.removeEventListener('click', state.clickHandler);
    state.clickHandler = undefined;
  }
}

function readSourceText(source: HTMLElement | undefined): string {
  if (!source) {
    return '';
  }
  const value = (source as HTMLInputElement).value;
  if (value !== undefined && value !== null) {
    return String(value);
  }
  return source.textContent ?? '';
}

// Clipboard availability is static for the lifetime of the page: it depends
// on isSecureContext, the presence of navigator.clipboard, and the page's
// Permissions-Policy — none of which change at runtime. We resolve it once
// during bootstrap (queryAvailability) and never publish further changes.
// The server-side facade still listens for `vaadin-clipboard-availability-
// change` to leave room for future permission-state tracking, but the
// client never emits the event under the current scope.
function resolveAvailability(): VaadinClipboardAvailability {
  if (!window.isSecureContext) {
    return 'UNSUPPORTED';
  }
  if (typeof navigator === 'undefined' || !navigator.clipboard) {
    return 'UNSUPPORTED';
  }
  // Chromium exposes document.featurePolicy; Firefox and Safari don't expose
  // any feature-policy introspection API. When absent, assume the API is
  // allowed.
  const doc = document as any;
  if (doc.featurePolicy && typeof doc.featurePolicy.allowsFeature === 'function') {
    try {
      if (!doc.featurePolicy.allowsFeature('clipboard-write')) {
        return 'UNSUPPORTED';
      }
    } catch (_e) {
      // Ignore and assume allowed.
    }
  }
  return 'AVAILABLE';
}

// Installs the paste handler if not already installed and bumps the ref
// count. The handler is shared across every server-side paste listener
// (start / failed / complete) on the same element and is released when the
// last listener is removed.
function installPasteHandler(element: HTMLElement): void {
  const state = stateOf(element);
  if (state.pasteHandler) {
    state.pasteRefCount = (state.pasteRefCount ?? 0) + 1;
    return;
  }
  state.pasteRefCount = 1;
  state.pasteHandler = async (e: ClipboardEvent) => {
    e.preventDefault();
    const data = e.clipboardData;
    const text = data?.getData('text/plain') || null;
    const html = data?.getData('text/html') || null;
    const fileObjs: File[] = [];
    if (data) {
      for (const item of data.items) {
        if (item.kind === 'file') {
          const file = item.getAsFile();
          if (file) {
            fileObjs.push(file);
          }
        }
      }
    }
    const fileMeta = fileObjs.map((f) => ({
      name: f.name || 'pasted-file',
      mimeType: f.type || '',
      size: f.size || 0
    }));

    element.dispatchEvent(
      new CustomEvent('vaadin-clipboard-paste-start', {
        detail: { text, html, files: fileMeta }
      })
    );

    let succeededCount = 0;
    const uploadUrl = element.getAttribute('__clipboard-paste-upload');
    if (uploadUrl && fileObjs.length > 0) {
      for (let i = 0; i < fileObjs.length; i++) {
        const file = fileObjs[i];
        const fd = new FormData();
        fd.append('file', file, file.name || 'pasted-file');
        try {
          const response = await fetch(uploadUrl, { method: 'POST', body: fd });
          if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
          }
          succeededCount++;
        } catch (err) {
          element.dispatchEvent(
            new CustomEvent('vaadin-clipboard-paste-failed', {
              detail: { ...fileMeta[i], reason: String(err) }
            })
          );
        }
      }
    }

    element.dispatchEvent(
      new CustomEvent('vaadin-clipboard-paste-complete', {
        detail: { text, html, fileCount: fileObjs.length, succeededCount }
      })
    );
  };
  element.addEventListener('paste', state.pasteHandler);
}

// Re-encodes the image as a PNG blob. `navigator.clipboard.write` only
// accepts a handful of MIME types across browsers (image/png is the one
// universally supported), so we cannot ship the original bytes when the
// source is e.g. SVG or JPEG. Drawing the already-decoded <img> onto a
// canvas avoids a second network fetch and works for any rasterizable
// source (PNG, JPEG, GIF, SVG with intrinsic size, ...).
//
// The returned promise is fed directly to `new ClipboardItem(...)` so the
// browser awaits it after the synchronous `clipboard.write` call. This is
// required by Safari, which consumes user activation on the first await
// inside the click handler — building the blob synchronously would lose
// the gesture and the write would be rejected.
function imageToPngBlob(img: HTMLImageElement): Promise<Blob> {
  return new Promise<Blob>((resolve, reject) => {
    const draw = () => {
      try {
        const width = img.naturalWidth || img.width;
        const height = img.naturalHeight || img.height;
        if (!width || !height) {
          reject(new Error('image has no intrinsic size'));
          return;
        }
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          reject(new Error('2D canvas context not available'));
          return;
        }
        ctx.drawImage(img, 0, 0, width, height);
        canvas.toBlob((png) => {
          if (png) {
            resolve(png);
          } else {
            reject(new Error('canvas.toBlob returned null'));
          }
        }, 'image/png');
      } catch (err) {
        reject(err);
      }
    };
    if (img.complete && img.naturalWidth > 0) {
      draw();
    } else {
      img.addEventListener('load', draw, { once: true });
      img.addEventListener('error', () => reject(new Error('image load failed')), { once: true });
    }
  });
}

function releasePasteHandler(element: HTMLElement): void {
  const state = elementState.get(element);
  if (!state || !state.pasteHandler) {
    return;
  }
  state.pasteRefCount = (state.pasteRefCount ?? 1) - 1;
  if (state.pasteRefCount <= 0) {
    element.removeEventListener('paste', state.pasteHandler);
    state.pasteHandler = undefined;
    state.pasteRefCount = 0;
  }
}

const $wnd = window as any;
$wnd.Vaadin ??= {};
$wnd.Vaadin.Flow ??= {};
$wnd.Vaadin.Flow.clipboard = {
  setupCopyOnClick(element: HTMLElement): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.clickHandler = () => {
      const text = (element as any).__clipboardText ?? '';
      navigator.clipboard.writeText(text).catch((err) => console.debug('clipboard.writeText failed', err));
    };
    element.addEventListener('click', state.clickHandler);
  },

  setupCopyOnClickWithCallbacks(element: HTMLElement, onSuccess: () => void, onError: () => void): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.clickHandler = () => {
      const text = (element as any).__clipboardText ?? '';
      navigator.clipboard.writeText(text).then(
        () => onSuccess(),
        () => onError()
      );
    };
    element.addEventListener('click', state.clickHandler);
  },

  setupCopyOnClickFromSource(element: HTMLElement, source: HTMLElement): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.source = source;
    state.clickHandler = () => {
      const text = readSourceText(state.source);
      navigator.clipboard.writeText(text).catch((err) => console.debug('clipboard.writeText failed', err));
    };
    element.addEventListener('click', state.clickHandler);
  },

  setupCopyOnClickFromSourceWithCallbacks(
    element: HTMLElement,
    source: HTMLElement,
    onSuccess: () => void,
    onError: () => void
  ): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.source = source;
    state.clickHandler = () => {
      const text = readSourceText(state.source);
      navigator.clipboard.writeText(text).then(
        () => onSuccess(),
        () => onError()
      );
    };
    element.addEventListener('click', state.clickHandler);
  },

  setupCopyImageOnClick(element: HTMLElement, image: HTMLElement): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.image = image;
    state.clickHandler = () => {
      const img = state.image as HTMLImageElement | undefined;
      if (!img?.src) {
        console.debug('clipboard.copyImage: image has no src');
        return;
      }
      const blobPromise = imageToPngBlob(img);
      // Pass the promise to ClipboardItem and call write() synchronously so
      // Safari accepts the user gesture; the browser awaits the blob.
      navigator.clipboard
        .write([new ClipboardItem({ 'image/png': blobPromise })])
        .catch((err) => console.debug('clipboard.copyImage failed', err));
    };
    element.addEventListener('click', state.clickHandler);
  },

  setupCopyImageOnClickWithCallbacks(
    element: HTMLElement,
    image: HTMLElement,
    onSuccess: () => void,
    onError: () => void
  ): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.image = image;
    state.clickHandler = () => {
      const img = state.image as HTMLImageElement | undefined;
      if (!img?.src) {
        console.debug('clipboard.copyImage: image has no src');
        onError();
        return;
      }
      const blobPromise = imageToPngBlob(img);
      navigator.clipboard.write([new ClipboardItem({ 'image/png': blobPromise })]).then(
        () => onSuccess(),
        () => onError()
      );
    };
    element.addEventListener('click', state.clickHandler);
  },

  cleanupCopyOnClick(element: HTMLElement): void {
    removeClickHandler(element);
    const state = elementState.get(element);
    if (state) {
      state.source = undefined;
      state.image = undefined;
    }
  },

  ensurePasteHandler(element: HTMLElement): void {
    installPasteHandler(element);
  },

  releasePasteHandler(element: HTMLElement): void {
    releasePasteHandler(element);
  },

  queryAvailability(): VaadinClipboardAvailability {
    return resolveAvailability();
  }
};

// Empty export to ensure TypeScript emits this as an ES module, which is
// required for Vite to load it via import.
export {};
