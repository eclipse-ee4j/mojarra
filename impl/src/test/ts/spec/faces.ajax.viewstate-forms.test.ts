/**
 * After an ajax response, faces.js puts the view state and client window in the forms which h:form rendered, and in
 * no other form of the page, so that a form which posts elsewhere never carries them.
 */

import { loadFacesJs } from "../test-setup";
import { installMockXHR, uninstallMockXHR, lastXHR, createAjaxForm } from "../test-helpers";

beforeAll(() => loadFacesJs());

const ajax = () => faces.ajax as Record<string, Function>;

describe("faces.ajax.response view state fields", () => {
    let form: HTMLFormElement;
    let button: HTMLButtonElement;
    let plainForm: HTMLFormElement;

    beforeEach(() => {
        installMockXHR();
        ({ form, button } = createAjaxForm());
        plainForm = document.createElement("form");
        plainForm.id = "plainForm";
        plainForm.method = "post";
        plainForm.action = "https://other.example/collect";
        document.body.appendChild(plainForm);
    });

    afterEach(() => {
        form?.remove();
        plainForm?.remove();
        uninstallMockXHR();
    });

    function respond(changes: string): void {
        lastXHR().respond(200, "", `<?xml version="1.0" encoding="UTF-8"?><partial-response id=""><changes>${changes}</changes></partial-response>`);
    }

    test("view state is not added to a post form which h:form did not render", () => {
        ajax().request(button, null, { render: "testForm" });
        respond('<update id="jakarta.faces.ViewState:0"><![CDATA[newState]]></update>');

        expect(plainForm.querySelector('input[name="jakarta.faces.ViewState"]')).toBeNull();
    });

    test("view state is not added to a post form which h:form did not render, also when it is rendered", () => {
        ajax().request(button, null, { render: "@all" });
        respond('<update id="jakarta.faces.ViewState:0"><![CDATA[newState]]></update>');

        expect(plainForm.querySelector('input[name="jakarta.faces.ViewState"]')).toBeNull();
    });

    test("view state is not added to a post form which h:form did not render, also when it is a render target", () => {
        ajax().request(button, null, { render: "plainForm" });
        respond('<update id="jakarta.faces.ViewState:0"><![CDATA[newState]]></update>');

        expect(plainForm.querySelector('input[name="jakarta.faces.ViewState"]')).toBeNull();
    });

    test("client window is not added to a post form which h:form did not render", () => {
        ajax().request(button, null, { render: "testForm" });
        respond('<update id="jakarta.faces.ClientWindow:0"><![CDATA[newWindow]]></update>');

        expect(plainForm.querySelector('input[name="jakarta.faces.ClientWindow"]')).toBeNull();
    });

    test("post form with a field named after its id but another value is not taken as rendered by h:form", () => {
        plainForm.appendChild(Object.assign(document.createElement("input"), { type: "hidden", name: "plainForm", value: "other" }));
        ajax().request(button, null, { render: "testForm" });
        respond('<update id="jakarta.faces.ViewState:0"><![CDATA[newState]]></update>');

        expect(plainForm.querySelector('input[name="jakarta.faces.ViewState"]')).toBeNull();
    });
});
