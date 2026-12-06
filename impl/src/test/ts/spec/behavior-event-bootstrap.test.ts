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
 * Tests for the delegated behavior event attribute bootstrap.
 *
 * The bootstrap runs the handler which the writer registered by the token in a `data-mojarra-on*` attribute when the
 * matching event is dispatched at its element. It exists for the `load` and `error` of an element whose fetch of an
 * external resource starts as the element is parsed, which can be dispatched before any script following the element
 * runs, so those handlers cannot be attached to the element afterwards. The attribute value is only ever a token, so
 * markup which did not come from the writer cannot run script through it.
 *
 * Only `error` is dispatched here: jsdom does not deliver a `load` dispatched at an element to a window capture
 * listener, where a browser does, so the `load` half of the contract is covered by an integration test instead.
 */

import { loadBehaviorEventBootstrap } from "../test-setup";

type DelegatedHandler = (this: Element, event: Event) => unknown;

const HANDLERS_SLOT = "__mojarraDelegatedHandlers";

let tokenSequence = 0;

beforeAll(() => loadBehaviorEventBootstrap());

beforeEach(() => {
    document.body.innerHTML = "";
    delete (window as unknown as Record<string, unknown>).probe;
    delete (window as unknown as Record<string, unknown>)[HANDLERS_SLOT];
});

function register(handler: DelegatedHandler): string {
    const w = window as unknown as Record<string, Record<string, DelegatedHandler>>;
    const token = "token" + tokenSequence++;
    (w[HANDLERS_SLOT] ??= {})[token] = handler;
    return token;
}

function appendScript(attributes: Record<string, string>): HTMLScriptElement {
    const script = document.createElement("script");

    for (const [name, value] of Object.entries(attributes)) {
        script.setAttribute(name, value);
    }

    document.body.appendChild(script);
    return script;
}

function setProbe(value: unknown): void {
    (window as unknown as Record<string, unknown>).probe = value;
}

function probe(): unknown {
    return (window as unknown as Record<string, unknown>).probe;
}

it("runs the registered handler of the event which was dispatched", () => {
    const element = appendScript({ "data-mojarra-onerror": register(() => setProbe("error")) });

    element.dispatchEvent(new Event("error"));

    expect(probe()).toBe("error");
});

it("runs the handler with the element as this and the event as event", () => {
    const element = appendScript({ "data-mojarra-onerror": register(function (event) { setProbe(this.tagName + ":" + event.type); }) });

    element.dispatchEvent(new Event("error"));

    expect(probe()).toBe("SCRIPT:error");
});

it("runs the handler at most once", () => {
    const token = register(() => setProbe(((probe() as number) || 0) + 1));
    const element = appendScript({ "data-mojarra-onerror": token });

    element.dispatchEvent(new Event("error"));
    element.setAttribute("data-mojarra-onerror", token);
    element.dispatchEvent(new Event("error"));

    expect(probe()).toBe(1);
    expect(element.hasAttribute("data-mojarra-onerror")).toBe(false);
});

/**
 * Runs a registration of the very shape RenderKitUtils.getDelegatedBehaviorEventRegistration writes.
 */
function runRegistration(token: string, handler: string): void {
    const script = document.createElement("script");
    script.textContent = "(window.__mojarraDelegatedHandlers||(window.__mojarraDelegatedHandlers={}))['" + token
        + "']=function(event){\n" + handler + "\n};";
    document.body.appendChild(script);
}

it("runs the handler of a registration as the writer writes it", () => {
    runRegistration("written", "window.probe = this.tagName + ':' + event.type; // and no more");
    const element = appendScript({ "data-mojarra-onerror": "written" });

    element.dispatchEvent(new Event("error"));

    expect(probe()).toBe("SCRIPT:error");
});

it("runs nothing for an attribute which carries script instead of a registered token", () => {
    const element = appendScript({ "data-mojarra-onerror": "window.probe = 'injected'" });

    element.dispatchEvent(new Event("error"));

    expect(probe()).toBeUndefined();
});

it("runs nothing for a token which names an inherited property", () => {
    register(() => setProbe("registered"));

    for (const token of ["__proto__", "constructor", "toString", "hasOwnProperty"]) {
        appendScript({ "data-mojarra-onerror": token }).dispatchEvent(new Event("error"));
    }

    expect(probe()).toBeUndefined();
});

it("runs nothing when no handler was registered at all", () => {
    appendScript({ "data-mojarra-onerror": "token" }).dispatchEvent(new Event("error"));

    expect(probe()).toBeUndefined();
});

it("leaves an event which the element has no handler for alone", () => {
    const element = appendScript({ "data-mojarra-onerror": register(() => setProbe("error")) });

    element.dispatchEvent(new Event("load"));

    expect(probe()).toBeUndefined();
    expect(element.hasAttribute("data-mojarra-onerror")).toBe(true);
});

it("leaves an element without a handler alone", () => {
    appendScript({ src: "any.js" }).dispatchEvent(new Event("error"));

    expect(probe()).toBeUndefined();
});

it("prevents the default of an event whose handler returns false", () => {
    const element = appendScript({ "data-mojarra-onerror": register(() => false) });
    const event = new Event("error", { cancelable: true });

    element.dispatchEvent(event);

    expect(event.defaultPrevented).toBe(true);
});

it("does not prevent the default of an event whose handler returns nothing", () => {
    const element = appendScript({ "data-mojarra-onerror": register(() => setProbe("error")) });
    const event = new Event("error", { cancelable: true });

    element.dispatchEvent(event);

    expect(event.defaultPrevented).toBe(false);
});

it("leaves an event whose target is not an element alone", () => {
    register(() => setProbe("error"));

    window.dispatchEvent(new Event("error"));
    document.dispatchEvent(new Event("error"));

    expect(probe()).toBeUndefined();
});

it("keeps the result of the outer handler when it dispatches a nested delegated event", () => {
    const inner = appendScript({ "data-mojarra-onerror": register(() => setProbe("inner")) });
    const outer = appendScript({ "data-mojarra-onerror": register(() => { inner.dispatchEvent(new Event("error")); return false; }) });
    const event = new Event("error", { cancelable: true });

    outer.dispatchEvent(event);

    expect(probe()).toBe("inner");
    expect(event.defaultPrevented).toBe(true);
});

it("installs its listeners only once however often it is loaded", () => {
    const addEventListener = jest.spyOn(window, "addEventListener");

    try {
        loadBehaviorEventBootstrap();

        const events = addEventListener.mock.calls.map(call => call[0]);
        expect(events).not.toContain("load");
        expect(events).not.toContain("error");
    }
    finally {
        addEventListener.mockRestore();
    }
});
