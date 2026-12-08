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
 * The text of an insert or error-message element of the partial response is the text of all of its CDATA sections
 * together, so a CDATA end sequence split over two sections arrives intact.
 */

import { loadFacesJs } from "../test-setup";
import { installMockXHR, uninstallMockXHR, lastXHR, createAjaxForm } from "../test-helpers";

beforeAll(() => loadFacesJs());

const ajax = () => faces.ajax as Record<string, Function>;

describe("faces.ajax.response with split CDATA sections", () => {
    let form: HTMLFormElement;
    let button: HTMLButtonElement;

    beforeEach(() => {
        installMockXHR();
        ({ form, button } = createAjaxForm());
    });

    afterEach(() => {
        form?.remove();
        uninstallMockXHR();
    });

    test("insert uses the text of all CDATA sections", () => {
        const container = document.createElement("div");
        const target = document.createElement("div");
        target.id = "splitInsertTarget";
        container.appendChild(target);
        document.body.appendChild(container);

        ajax().request(button, null);
        const xml = '<?xml version="1.0" encoding="UTF-8"?><partial-response id=""><changes>'
            + '<insert><before id="splitInsertTarget"><![CDATA[<div id="splitInserted" title="a]]]]><![CDATA[>b">new</div>]]></before></insert>'
            + '</changes></partial-response>';
        lastXHR().respond(200, "", xml);

        const inserted = document.getElementById("splitInserted");
        expect(inserted).not.toBeNull();
        expect(inserted!.getAttribute("title")).toBe("a]]>b");
        container.remove();
    });

    test("error message uses the text of all CDATA sections", () => {
        const errors: Record<string, unknown>[] = [];
        ajax().request(button, null, { onerror: (data: Record<string, unknown>) => errors.push(data) });

        const xml = '<?xml version="1.0" encoding="UTF-8"?><partial-response id=""><error><error-name>SomeError</error-name>'
            + '<error-message><![CDATA[a]]]]><![CDATA[>b]]></error-message></error></partial-response>';
        lastXHR().respond(200, "", xml);

        expect(errors.length).toBe(1);
        expect(errors[0].errorMessage).toBe("a]]>b");
    });
});
