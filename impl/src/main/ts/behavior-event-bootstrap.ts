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

/*
 * Bundle entry for the delegated behavior event attribute bootstrap.
 *
 * Rendered inline, ahead of every element which can carry a `data-mojarra-on*` attribute, and therefore deliberately
 * kept apart from the faces.js bundle: it must run before the first resource element is parsed, which a `<script src>`
 * anywhere in the document cannot be relied upon to do.
 *
 * The `load` and `error` of an element whose fetch of an external resource starts as the element is parsed can be
 * dispatched before any script following the element runs, so a handler for those cannot be attached to the element
 * afterwards. The writer registers it instead, by a random token, from a script ahead of the element, and the element
 * carries only that token. The listeners capture at the window because a resource load event does not bubble.
 *
 * The handler source is never read from the element, so markup which did not come from the writer cannot run script
 * through such an attribute.
 */

import { WindowAsDict } from "./faces/dom";

const ATTRIBUTE_PREFIX = "data-mojarra-on";

// Must spell the same name as RenderKitUtils.DELEGATED_BEHAVIOR_EVENT_HANDLERS.
const HANDLERS_SLOT = "__mojarraDelegatedHandlers";
const INSTALLED_SLOT = "__mojarraDelegatedInstalled";

type DelegatedHandler = (this: Element, event: Event) => unknown;

/**
 * Takes the handler registered by the given token out of the registry, so that it runs at most once.
 */
function takeHandler(token: string): DelegatedHandler | undefined {
    const handlers = (window as unknown as WindowAsDict)[HANDLERS_SLOT] as Record<string, DelegatedHandler> | undefined;

    if (!handlers || !Object.prototype.hasOwnProperty.call(handlers, token)) {
        return undefined;
    }

    const handler = handlers[token];
    delete handlers[token];
    return handler;
}

/**
 * Runs the handler registered by the token of the delegated behavior event attribute matching the given event, if its
 * target carries one. The attribute is removed first, so that it runs at most once.
 */
function run(event: Event): void {
    const element = event.target as Element;
    const name = ATTRIBUTE_PREFIX + event.type;

    if (!element || element.nodeType !== Node.ELEMENT_NODE || !element.hasAttribute(name)) {
        return;
    }

    const token = element.getAttribute(name) as string;
    element.removeAttribute(name);
    const handler = takeHandler(token);

    if (typeof handler === "function" && handler.call(element, event) === false) {
        event.preventDefault();
    }
}

const global = window as unknown as WindowAsDict;

// An ajax response carrying a delegated attribute brings the bootstrap along again, so the listeners are installed
// at most once per document however often that happens.
if (!global[INSTALLED_SLOT]) {
    global[INSTALLED_SLOT] = true;
    window.addEventListener("load", run, true);
    window.addEventListener("error", run, true);
}
