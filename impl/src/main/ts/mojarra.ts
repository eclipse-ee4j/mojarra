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
 * Mojarra-private companion to the public `faces` namespace.
 *
 * Used by Mojarra's own renderers (command link/button, ajax behaviour,
 * command script) to invoke faces.ajax.request() and to manage hidden
 * form parameters. Not part of the Jakarta Faces spec.
 */

import { BEHAVIOR_EVENT_PARAM } from "./faces/constants";

/** Hidden input elements added by {@link apf}, tracked on the form for later removal. */

export interface MojarraNamespace {
    /** Cached return value of faces.getProjectStage(). */
    projectStageCache?: string;

    /** Delete the hidden parameters previously added by {@link apf}. */
    dpf(f: HTMLFormElement): void;

    /** Add hidden parameters to the form, tracked for later removal by {@link dpf}. */
    apf(f: HTMLFormElement, pvp: Record<string, string>): void;

    /** Submit the form (command link/button) with optional target, adding then removing hidden params. */
    cljs(f: HTMLFormElement, pvp: Record<string, string>, t?: string): void;

    /** Invoke `f` with `t` as `this` and `e` as the first argument. */
    facescbk<T, E, R>(f: (this: T, e: E) => R, t: T, e: E): R;

    /** Trigger a faces.ajax.request() call from an AjaxBehaviorRenderer-rendered script. */
    ab(s: Element | string, e?: Event, n?: string, ex?: string, re?: string, op?: Record<string, unknown>): void;

    /** Register a window-load callback (used by command script with autorun=true). */
    l(callback: () => void): void;

    /** Add chained event listener to the element with the given id; if any script returns `false`, the remaining scripts are skipped and `event.preventDefault()` is called. */
    ael(id: string, ev: string, scripts: string[]): void;
}

declare global {
    interface Window {
        mojarra: MojarraNamespace;
    }
}

const mojarra: MojarraNamespace = window.mojarra ?? ({} as MojarraNamespace);
window.mojarra = mojarra;

const addedParameters = new WeakMap<HTMLFormElement, HTMLInputElement[]>();

mojarra.dpf = function dpf(f) {
    const adp = addedParameters.get(f);
    if (adp) {
        for (const param of adp) {
            param.remove();
        }
        addedParameters.delete(f);
    }
};

mojarra.apf = function apf(f, pvp) {
    const adp: HTMLInputElement[] = [];
    addedParameters.set(f, adp);
    for (const k of Object.keys(pvp)) {
        const p = document.createElement("input");
        p.type = "hidden";
        p.name = k;
        p.value = pvp[k];
        f.appendChild(p);
        adp.push(p);
    }
};

mojarra.cljs = function cljs(f, pvp, t) {
    mojarra.apf(f, pvp);
    const ft = f.getAttribute("target");
    if (t) {
        f.setAttribute("target", t);
    }

    const input = document.createElement("input");
    input.type = "submit";
    f.appendChild(input);
    input.click();
    input.remove();

    if (ft === null) {
        f.removeAttribute("target");
    }
    else {
        f.setAttribute("target", ft);
    }
    mojarra.dpf(f);
};

mojarra.facescbk = function facescbk(f, t, e) {
    return f.call(t, e);
};

mojarra.ab = function ab(s, e, n, ex, re, op) {
    if (!op) op = {};
    if (n)   op[BEHAVIOR_EVENT_PARAM] = n;
    if (ex)  op["execute"] = ex;
    if (re)  op["render"] = re;
    window.faces.ajax.request(s, e, op);
};

mojarra.l = function l(callback) {
    if (document.readyState === "complete") {
        setTimeout(callback);
    }
    else {
        window.addEventListener("load", callback);
    }
};

mojarra.ael = function ael(id, ev, scripts) {
    const el = document.getElementById(id)!;
    el.addEventListener(ev, function(event) {
        if ((window.faces.util.chain as (...args: unknown[]) => unknown)(el, event, ...scripts) === false) {
            event.preventDefault();
        }
    });
};
