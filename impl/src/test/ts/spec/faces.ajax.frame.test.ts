/**
 * Tests for the iframe transport of faces.ajax.request, which sends a multipart form with a file input.
 *
 * A request through the iframe never completes in jsdom, so it stays in the request queue. That is why these tests live
 * in their own file, with their own faces.js.
 */

import { loadFacesJs } from "../test-setup";
import { installMockXHR, uninstallMockXHR, getXHRInstances, createAjaxForm } from "../test-helpers";

beforeAll(() => loadFacesJs());

const ajax = () => faces.ajax as Record<string, Function>;

/**
 * A browser lets a form field named like a form property hide that property. jsdom does not, so the test hides it the
 * same way the browser does.
 */
describe("faces.ajax.request: iframe transport with form fields named like form properties", () => {
    let form: HTMLFormElement;
    let button: HTMLButtonElement;

    beforeEach(() => {
        installMockXHR();
        ({ form, button } = createAjaxForm());
    });

    afterEach(() => {
        form?.remove();
        document.querySelectorAll("iframe").forEach((frame) => frame.remove());
        uninstallMockXHR();
    });

    function hideFormProperty(name: string): void {
        const field = Object.assign(document.createElement("input"), { type: "text", name });
        form.appendChild(field);
        Object.defineProperty(form, name, { get: () => field, configurable: true });
    }

    test("fields named enctype, target and submit do not keep a multipart form with a file input from being sent through the iframe", () => {
        form.setAttribute("enctype", "multipart/form-data");
        form.appendChild(Object.assign(document.createElement("input"), { type: "file", id: "upload", name: "upload" }));
        hideFormProperty("enctype");
        hideFormProperty("target");
        hideFormProperty("submit");
        const submit = jest.spyOn(HTMLFormElement.prototype, "submit").mockImplementation(() => undefined);

        try {
            ajax().request(button, null, { execute: "upload" });

            const frameName = form.getAttribute("target");
            expect(getXHRInstances()).toHaveLength(0);
            expect(frameName).toBeTruthy();
            expect(document.querySelector(`iframe[name='${frameName}']`)).not.toBeNull();
            expect(submit).toHaveBeenCalledTimes(1);
        } finally {
            submit.mockRestore();
        }
    });
});
