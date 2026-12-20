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
 * Tests for how faces.js finds the scripts and stylesheets in the markup of a partial response.
 * Only script, link and style elements count, as the browser would parse them: such markup within an attribute value
 * or within text is data, and must stay data after the update.
 */

import { loadFacesJs } from "../test-setup";
import { installMockXHR, uninstallMockXHR, lastXHR, createAjaxForm } from "../test-helpers";

beforeAll(() => loadFacesJs());

const ajax = () => faces.ajax as Record<string, Function>;

describe("faces.ajax.response: script and link markup that is not an element", () => {
    let form: HTMLFormElement;
    let button: HTMLButtonElement;
    let originalBody: string;
    const w = window as unknown as Record<string, unknown>;

    beforeEach(() => {
        originalBody = document.body.innerHTML;
        installMockXHR();
        ({ form, button } = createAjaxForm());
        w.__scriptRuns = [];
    });

    afterEach(() => {
        form?.remove();
        uninstallMockXHR();
        delete w.__scriptRuns;
        document.getElementById("markupTarget")?.remove();
        document.head.querySelectorAll('link[href*="evil"], link[href*="good"]').forEach(link => link.remove());
        document.head.querySelectorAll("style").forEach(style => /#(evil|good)/.test(style.textContent ?? "") && style.remove());
        document.head.querySelectorAll('script[src^="/test/"], script[src*="jakarta.faces.resource/faces.js"]').forEach(script => script.remove());
        document.body.innerHTML = originalBody;
        Array.from(document.body.attributes).forEach(attribute => document.body.removeAttribute(attribute.name));
    });

    function respond(changes: string): void {
        ajax().request(button, null);
        lastXHR().respond(200, "", `<?xml version="1.0" encoding="UTF-8"?><partial-response id=""><changes>${changes}</changes></partial-response>`);
    }

    function update(tag: string, html: string): HTMLElement {
        const target = document.createElement(tag);
        target.id = "markupTarget";
        if (tag === "td") {
            const table = document.createElement("table");
            table.id = "markupTable";
            table.createTBody().insertRow().appendChild(target);
            document.body.appendChild(table);
        } else {
            document.body.appendChild(target);
        }
        respond(`<update id="markupTarget"><![CDATA[<${tag} id="markupTarget">${html}</${tag}>]]></update>`);
        return document.getElementById("markupTarget")!;
    }

    test("script markup in an attribute value is not run, and the value is kept", () => {
        const href = "https://x.test/<script>window.__scriptRuns.push('attribute')</script>";
        const target = update("div", `<a id="link" href="${href}">site</a><script>window.__scriptRuns.push("element")</script>`);

        expect(w.__scriptRuns).toEqual(["element"]);
        expect(target.querySelector("#link")!.getAttribute("href")).toBe(href);
    });

    test("script markup in an attribute value of a table cell is not run", () => {
        update("td", '<a href="/p#<script>window.__scriptRuns.push(1)</script>">site</a>');
        document.getElementById("markupTable")?.remove();

        expect(w.__scriptRuns).toEqual([]);
    });

    test("script markup in the text of a textarea is not run, and the text is kept", () => {
        const target = update("div", '<textarea id="text">&lt;script&gt;window.__scriptRuns.push(1)&lt;/script&gt;</textarea>');

        expect(w.__scriptRuns).toEqual([]);
        expect((target.querySelector("#text") as HTMLTextAreaElement).value).toBe("<script>window.__scriptRuns.push(1)</script>");
    });

    test.each([
        ["noscript", '<noscript><script>window.__scriptRuns.push(1)</script></noscript>'],
        ["comment", '<!-- <script>window.__scriptRuns.push(1)</script> -->'],
    ])("script markup in a %s is not run", (_, html) => {
        update("div", html);

        expect(w.__scriptRuns).toEqual([]);
    });

    test("script in a template is not run, and stays in the template content", () => {
        const target = update("div", '<template id="template"><script>window.__scriptRuns.push(1)</script></template>');

        expect(w.__scriptRuns).toEqual([]);
        expect((target.querySelector("#template") as HTMLTemplateElement).content.querySelectorAll("script").length).toBe(1);
    });

    test("script in an inline svg is run", () => {
        update("div", '<svg><script>window.__scriptRuns.push("svg")</script></svg>');

        expect(w.__scriptRuns).toEqual(["svg"]);
    });

    test("script with src is added to the head with the decoded url and the nonce of faces.js", () => {
        const facesScript = document.createElement("script");
        facesScript.setAttribute("src", "/app/jakarta.faces.resource/faces.js");
        facesScript.nonce = "n0nce";
        document.head.appendChild(facesScript);

        update("div", '<script src="/test/a.js?x=1&amp;y=2"></script>');

        const added = document.head.querySelectorAll('script[src^="/test/"]');
        expect(Array.from(added).map(script => script.getAttribute("src"))).toEqual(["/test/a.js?x=1&y=2"]);
        expect((added[0] as HTMLScriptElement).nonce).toBe("n0nce");
    });

    test("script with src which is already loaded is not added again", () => {
        const loaded = document.createElement("script");
        loaded.setAttribute("src", "/test/a.js?x=1&y=2");
        document.head.appendChild(loaded);

        update("div", '<script src="/test/a.js?x=1&amp;y=2"></script>');

        expect(document.head.querySelectorAll('script[src^="/test/"]').length).toBe(1);
    });

    test("script after a script with src runs only once the src script is loaded", () => {
        update("div", '<script src="/test/b.js"></script><script>window.__scriptRuns.push("after")</script>');

        expect(w.__scriptRuns).toEqual([]);
        document.head.querySelector('script[src="/test/b.js"]')!.dispatchEvent(new Event("load"));
        expect(w.__scriptRuns).toEqual(["after"]);
    });

    test("script after a script with src which fails to load still runs", () => {
        update("div", '<script src="/test/b.js"></script><script>window.__scriptRuns.push("after")</script>');

        expect(w.__scriptRuns).toEqual([]);
        document.head.querySelector('script[src="/test/b.js"]')!.dispatchEvent(new Event("error"));
        expect(w.__scriptRuns).toEqual(["after"]);
    });

    test("script with src which occurs twice in one update is added once", () => {
        update("div", '<script src="/test/c.js"></script><script src="/test/c.js"></script><script>window.__scriptRuns.push("after")</script>');

        expect(document.head.querySelectorAll('script[src="/test/c.js"]').length).toBe(1);
        document.head.querySelector('script[src="/test/c.js"]')!.dispatchEvent(new Event("load"));
        expect(w.__scriptRuns).toEqual(["after"]);
    });

    test.each([
        ["script hiding", '\n<!--\nwindow.__scriptRuns.push(1)\n//-->'],
        ["XHTML CDATA", '\n//<![CDATA[\nwindow.__scriptRuns.push(1)\n//]]]]><![CDATA[>\n'],
        ["leading block comment", '\n/**\n * Comment.\n */\nwindow.__scriptRuns.push(1)'],
        ["script hiding and block comment", '\n<!--\n/** Comment. */\nwindow.__scriptRuns.push(1)\n//-->'],
    ])("inline script with %s is run", (_, code) => {
        update("div", `<script>${code}</script>`);

        expect(w.__scriptRuns).toEqual([1]);
    });

    test("inline script with code between two comments on one line is run completely", () => {
        update("div", '<script>/** a */ window.__scriptRuns.push(1); /* b */ window.__scriptRuns.push(2)</script>');

        expect(w.__scriptRuns).toEqual([1, 2]);
    });

    test("inline script with many leading blank lines does not stall the update", () => {
        const start = performance.now();
        update("div", `<script>${"\n        ".repeat(17)}window.__scriptRuns.push(1)</script>`);

        expect(w.__scriptRuns).toEqual([1]);
        expect(performance.now() - start).toBeLessThan(1000);
    });

    test("body update: only the stylesheet links are added to the head, each once", () => {
        respond('<update id="jakarta.faces.ViewRoot"><![CDATA[<html xmlns="http://www.w3.org/1999/xhtml"><head>' +
            '<link rel="icon" href="/test/style-icon.ico"/><link rel="preload" as="style" href="/test/style-preload.css"/>' +
            '<link rel="Stylesheet" href="/test/style.css"/></head>' +
            '<body><link rel="stylesheet" href="/test/style.css"/></body></html>]]></update>');

        const added = Array.from(document.head.querySelectorAll('link[href^="/test/style"]'));
        added.forEach(link => link.remove());
        expect(added.map(link => link.getAttribute("href"))).toEqual(["/test/style.css"]);
        expect(added[0].getAttribute("rel")).toBe("Stylesheet");
    });

    const addedStylesheets = (): string[][] => {
        const added = Array.from(document.head.querySelectorAll<HTMLLinkElement>('link[href^="/test/style"]'));
        added.forEach(link => link.remove());
        return added.map(link => [link.rel, link.getAttribute("href")!, link.media]);
    };

    const viewRootUpdate = (head: string) => `<update id="jakarta.faces.ViewRoot"><![CDATA[<html><head>${head}</head><body></body></html>]]></update>`;
    const resourceUpdate = (head: string) => `<update id="jakarta.faces.Resource"><![CDATA[${head}]]></update>`;

    describe.each([["view root", viewRootUpdate], ["resource", resourceUpdate]])("%s update", (_, updateOf) => {
        test("style preload which its onload turns into a stylesheet is added as a stylesheet", () => {
            respond(updateOf('<link rel="preload" href="/test/style.css" as="style" onload="this.onload=null;this.rel=\'stylesheet\'"/>' +
                '<noscript><link rel="stylesheet" href="/test/style.css"/></noscript>'));

            expect(addedStylesheets()).toEqual([["stylesheet", "/test/style.css", ""]]);
        });

        test("preload without onload, or of something else than a style, is not added", () => {
            respond(updateOf('<link rel="preload" href="/test/style.css" as="style"/><link rel="preload" href="/test/style.woff2" as="font" onload="void 0"/>'));

            expect(addedStylesheets()).toEqual([]);
        });

        test("same stylesheet with another media is added for each media, once", () => {
            respond(updateOf('<link rel="stylesheet" href="/test/style.css" media="print"/><link rel="stylesheet" href="/test/style.css" media="screen"/>' +
                '<link rel="stylesheet" href="/test/style.css" media="print"/>'));

            expect(addedStylesheets()).toEqual([["stylesheet", "/test/style.css", "print"], ["stylesheet", "/test/style.css", "screen"]]);
        });

        test("stylesheet which the page has for another media only is added", () => {
            document.head.insertAdjacentHTML("beforeend", '<link rel="stylesheet" href="/test/style.css" media="print"/>');

            respond(updateOf('<link rel="stylesheet" href="/test/style.css" media="print"/><link rel="stylesheet" href="/test/style.css"/>'));

            expect(addedStylesheets()).toEqual([["stylesheet", "/test/style.css", "print"], ["stylesheet", "/test/style.css", ""]]);
        });
    });

    test("insert: script markup in an attribute value is not run", () => {
        const target = document.createElement("div");
        target.id = "markupTarget";
        document.body.appendChild(target);

        respond('<insert><after id="markupTarget"><![CDATA[<a id="markupInserted" href="/p/<script>window.__scriptRuns.push(1)</script>">site</a>]]></after></insert>');
        document.getElementById("markupInserted")?.remove();

        expect(w.__scriptRuns).toEqual([]);
    });

    test("resource update: link and script markup in an attribute value is neither loaded nor run", () => {
        respond('<update id="jakarta.faces.Resource"><![CDATA[' +
            '<span title="<link rel=&quot;stylesheet&quot; href=&quot;/evil.css&quot;/><script>window.__scriptRuns.push(1)</script>"></span>' +
            '<link type="text/css" rel="stylesheet" href="/good.css" />' +
            ']]></update>');

        expect(w.__scriptRuns).toEqual([]);
        expect(document.head.querySelector('link[href*="evil"]')).toBeNull();
        expect(document.head.querySelector('link[href="/good.css"]')).not.toBeNull();
    });

    test("resource update: style markup in an attribute value or in the text of a textarea adds no style", () => {
        const stylesBefore = document.head.querySelectorAll("style").length;

        respond('<update id="jakarta.faces.Resource"><![CDATA[' +
            '<span title="<style>#evil { color: red; }</style>"></span>' +
            '<textarea><style>#evil { color: blue; }</style></textarea>' +
            '<style>#good { color: green; }</style>' +
            ']]></update>');

        const styles = Array.from(document.head.querySelectorAll("style"), style => style.textContent);
        expect(styles.length).toBe(stylesBefore + 1);
        expect(styles.filter(text => text?.includes("#evil"))).toEqual([]);
        expect(styles[styles.length - 1]).toBe("#good { color: green; }");
    });

    test("body update: script markup in an attribute value is not run, and script elements are", () => {
        respond('<update id="jakarta.faces.ViewRoot"><![CDATA[<html xmlns="http://www.w3.org/1999/xhtml"><head></head>' +
            '<body class="updated"><a id="link" href="/p/<script>window.__scriptRuns.push(&quot;attribute&quot;)</script>">site</a>' +
            '<script>window.__scriptRuns.push("element")</script></body></html>]]></update>');

        expect(w.__scriptRuns).toEqual(["element"]);
        expect(document.body.className).toBe("updated");
        expect(document.getElementById("link")).not.toBeNull();
        expect(document.body.querySelector("script")).toBeNull();
    });

    test.each(["noscript", "xmp", "iframe", "noembed", "noframes"])("body update: escaped markup in %s stays text", tag => {
        respond('<update id="jakarta.faces.ViewRoot"><![CDATA[<html xmlns="http://www.w3.org/1999/xhtml"><head></head><body>' +
            `<${tag} id="raw">&lt;/${tag}&gt;&lt;img id="injected" src="x" onerror="window.__scriptRuns.push(1)"&gt;</${tag}>` +
            '</body></html>]]></update>');

        expect(document.getElementById("injected")).toBeNull();
        expect(w.__scriptRuns).toEqual([]);
    });

    test("body update: markup without a parsed body reports malformedXML and keeps the body", () => {
        const before = document.body.innerHTML;
        const errors: Record<string, unknown>[] = [];
        ajax().request(button, null, { onerror: (data: Record<string, unknown>) => errors.push(data) });
        lastXHR().respond(200, "", '<?xml version="1.0" encoding="UTF-8"?><partial-response id=""><changes>' +
            '<update id="jakarta.faces.ViewRoot"><![CDATA[<html><head></head><frameset><frame></frameset>' +
            '<body><script>window.__scriptRuns.push(1)</script></body></html>]]></update></changes></partial-response>');

        expect(errors.map(error => `${error.status}:${error.description}`)).toEqual(["malformedXML:Can't find body tag in returned document."]);
        expect(document.body.innerHTML).toBe(before);
        expect(w.__scriptRuns).toEqual([]);
    });

    test("body update: an inline event handler of the new body works", () => {
        respond('<update id="jakarta.faces.ViewRoot"><![CDATA[<html xmlns="http://www.w3.org/1999/xhtml"><head></head><body>' +
            '<button id="handler" type="button" onclick="window.__scriptRuns.push(&quot;clicked&quot;)">x</button></body></html>]]></update>');

        (document.getElementById("handler") as HTMLButtonElement).click();

        expect(w.__scriptRuns).toEqual(["clicked"]);
    });
});
