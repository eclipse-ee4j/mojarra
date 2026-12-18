///
/// Copyright (c) 2026 Contributors to the Eclipse Foundation.
///
/// This program and the accompanying materials are made available under the
/// terms of the Eclipse Public License v. 2.0, which is available at
/// http://www.eclipse.org/legal/epl-2.0.
///
/// This Source Code may also be made available under the following Secondary
/// Licenses when the conditions for such availability set forth in the
/// Eclipse Public License v. 2.0 are satisfied: GNU General Public License,
/// version 2 with the GNU Classpath Exception, which is available at
/// https://www.gnu.org/software/classpath/license.html.
///
/// SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0
///

/**
 * Internal DOM helpers shared across the `faces` namespace modules.
 * Not part of the public Jakarta Faces JavaScript API.
 */

/**
 * `Window` augmented with a string-keyed index signature, for the few places
 * the impl resolves a global by name (e.g. `window[fn]` lookups in
 * `faces.push.init` and the `__facesChain*` slots in `faces.util.chain`).
 */
export type WindowAsDict = Window & { [key: string]: unknown };

/** Get the head from the document. */
export const getHead = (): HTMLElement => {
    return document.head || document.getElementsByTagName("head")[0] || document.documentElement;
};

/**
 * Get the nonce from the faces.js script element for CSP support.
 * Captured at load time via document.currentScript for robustness, with DOM query fallback.
 */
export const getNonce: () => string | undefined = (() => {
    const loadTimeNonce = document.currentScript ? document.currentScript.nonce : undefined;
    return () => {
        if (loadTimeNonce) {
            return loadTimeNonce;
        }
        const thisScript = document.querySelector<HTMLScriptElement>("script[src*='jakarta.faces.resource/faces.js']");
        return thisScript ? thisScript.nonce : undefined;
    };
})();

/** Execute a script string in the given head element with the given CSP nonce. */
export const executeScriptWithNonce = (head: HTMLElement, script: string, nonce: string | undefined): void => {
    const scriptNode = document.createElement("script");
    scriptNode.nonce = nonce as string;
    scriptNode.text = script;
    head.appendChild(scriptNode);
    head.removeChild(scriptNode);
};

/** If a string (primitive or String object) is given, look up the element by id; otherwise return the element as-is, or null if unset. */
export const getElemById = function getElemById(elementOrId: Element | string | null | undefined): Element | null {
    return (typeof elementOrId === "string" || elementOrId instanceof String) ? document.getElementById(elementOrId as string) : (elementOrId ?? null);
};

/**
 * Find a child element by its `name` attribute, or null if not found.
 * @param element the DOM base element
 * @param name the value of the name attribute
 */
export const getElementByName = function(element: Element | Document, name: string): Element | null {
    return element.querySelector("[name='" + name + "']");
};

/**
 * Find an input element inside a form identified by name attribute, or null if not found.
 * Accesses by indexed property first (HTMLFormElement maps name → element/RadioNodeList),
 * falls back to a querySelector by name.
 */
export const getFormInputElementByName = function(form: HTMLFormElement, inputElementName: string): Element | null {
    return inputElementName in form ? (form as any)[inputElementName] : getElementByName(form, inputElementName);
};

/** Get a property of the given form, also when a field of the form is named like the property. */
export const getFormProperty = function<K extends keyof HTMLFormElement>(form: HTMLFormElement, name: K): HTMLFormElement[K] {
    for (let prototype: object | null = HTMLFormElement.prototype; prototype; prototype = Object.getPrototypeOf(prototype)) {
        const descriptor = Object.getOwnPropertyDescriptor(prototype, name);
        if (descriptor) {
            return descriptor.get ? descriptor.get.call(form) : descriptor.value;
        }
    }
    return form[name];
};

/** True if one of the elements contains a child whose `name` attribute equals `name`. */
export const containsNamedChild = function(elements: Element[], name: string): boolean {
    return elements.some(elem => !!getElementByName(elem, name));
};
