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
  pasteHandler?: (e: ClipboardEvent) => void;
  source?: HTMLElement;
  image?: HTMLElement;
  text?: string;
}

const elementState: WeakMap<HTMLElement, ClipboardElementState> = new WeakMap();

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

  setupCopyImageOnClick(element: HTMLElement, image: HTMLElement): void {
    removeClickHandler(element);
    const state = stateOf(element);
    state.image = image;
    state.clickHandler = async () => {
      const src = (state.image as HTMLImageElement | undefined)?.src;
      if (!src) {
        return;
      }
      try {
        const response = await fetch(src);
        const blob = await response.blob();
        await navigator.clipboard.write([new ClipboardItem({ [blob.type]: blob })]);
      } catch (err) {
        console.debug('clipboard.copyImage failed', err);
      }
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

  setupPasteListener(
    element: HTMLElement,
    channel: (text: string | null, html: string | null, fileCount: number) => void
  ): void {
    const state = stateOf(element);
    if (state.pasteHandler) {
      element.removeEventListener('paste', state.pasteHandler);
    }
    state.pasteHandler = async (e: ClipboardEvent) => {
      e.preventDefault();
      const data = e.clipboardData;
      if (!data) {
        channel(null, null, 0);
        return;
      }
      const text = data.getData('text/plain') || null;
      const html = data.getData('text/html') || null;
      const files: File[] = [];
      for (let i = 0; i < data.items.length; i++) {
        if (data.items[i].kind === 'file') {
          const file = data.items[i].getAsFile();
          if (file) {
            files.push(file);
          }
        }
      }
      const uploadUrl = element.getAttribute('__clipboard-paste-upload');
      if (uploadUrl && files.length > 0) {
        for (const file of files) {
          const fd = new FormData();
          fd.append('file', file, file.name || 'pasted-file');
          await fetch(uploadUrl, { method: 'POST', body: fd });
        }
      }
      channel(text, html, files.length);
    };
    element.addEventListener('paste', state.pasteHandler);
  },

  cleanupPasteListener(element: HTMLElement): void {
    const state = elementState.get(element);
    if (state?.pasteHandler) {
      element.removeEventListener('paste', state.pasteHandler);
      state.pasteHandler = undefined;
    }
  },

  queryAvailability(): VaadinClipboardAvailability {
    return resolveAvailability();
  }
};

// Empty export to ensure TypeScript emits this as an ES module, which is
// required for Vite to load it via import.
export {};
