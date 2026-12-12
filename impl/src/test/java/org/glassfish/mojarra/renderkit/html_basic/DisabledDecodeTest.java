/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0, which is available at
 * http://www.eclipse.org/legal/epl-2.0.
 *
 * This Source Code may also be made available under the following Secondary
 * Licenses when the conditions for such availability set forth in the
 * Eclipse Public License v. 2.0 are satisfied: GNU General Public License,
 * version 2 with the GNU Classpath Exception, which is available at
 * https://www.gnu.org/software/classpath/license.html.
 *
 * SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0
 */

package org.glassfish.mojarra.renderkit.html_basic;

import static java.util.Collections.emptyEnumeration;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.faces.application.Application;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UISelectItems;
import jakarta.faces.component.behavior.AjaxBehavior;
import jakarta.faces.component.html.HtmlInputFile;
import jakarta.faces.component.html.HtmlPanelGroup;
import jakarta.faces.component.html.HtmlSelectManyListbox;
import jakarta.faces.component.html.HtmlSelectOneMenu;
import jakarta.faces.component.html.HtmlSelectOneRadio;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.IntegerConverter;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;
import jakarta.faces.render.RenderKit;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;

import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * A request cannot decode what the view does not offer to submit: a disabled select item, also when it sits in a group, when its group is disabled, or when the
 * submitted value only converts to it; a component which is disabled by attribute and has client behaviors; and files, when the request is not multipart or
 * carries no file part, also when a request parameter carries the client id. A checkbox or radio item of a disabled group renders disabled.
 */
class DisabledDecodeTest {

    private final Map<String, String> requestParameters = new HashMap<>();
    private final Map<String, String[]> requestParameterValues = new HashMap<>();
    private ExternalContext externalContext;
    private FacesContext context;

    @BeforeEach
    void setUp() {
        externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestParameterMap()).thenReturn(requestParameters);
        when(externalContext.getRequestParameterValuesMap()).thenReturn(requestParameterValues);
        Application application = mock(Application.class);
        when(application.createConverter(Integer.class)).thenReturn(new IntegerConverter());
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getApplication()).thenReturn(application);
        when(context.getAttributes()).thenReturn(new HashMap<>());
        when(context.getRenderKit()).thenReturn(mock(RenderKit.class));
    }

    @Test
    void selectOneDecodesNoDisabledItem() {
        assertEquals("user", decodeSelectOne("user"));
        assertEquals(RenderKitUtils.NO_VALUE, decodeSelectOne("admin"));
        assertEquals(RenderKitUtils.NO_VALUE, decodeSelectOne("root"));
        assertEquals(RenderKitUtils.NO_VALUE, decodeSelectOne("02"));
    }

    @Test
    void selectOneDecodesNoValueWhichConvertsByTypeToDisabledItem() {
        HtmlSelectOneMenu select = new HtmlSelectOneMenu();
        select.setId("select");
        UISelectItems items = new UISelectItems();
        items.setValue(List.of(new SelectItem(1), new SelectItem(2, "two", null, true)));
        select.getChildren().add(items);
        requestParameters.put("select", "02");

        new MenuRenderer().decode(context, select);

        assertEquals(RenderKitUtils.NO_VALUE, select.getSubmittedValue());
    }

    @Test
    void selectManyDecodesNoDisabledItem() {
        HtmlSelectManyListbox select = select(new HtmlSelectManyListbox());
        requestParameterValues.put("select", new String[] { "user", "admin", "root", "02" });

        new ListboxRenderer().decode(context, select);

        assertEquals(List.of("user"), List.of((String[]) select.getSubmittedValue()));
    }

    @Test
    void radioGroupDecodesNoDisabledItem() {
        when(context.getNamingContainerSeparatorChar()).thenReturn(':');
        HtmlSelectOneRadio radio = select(new HtmlSelectOneRadio());
        requestParameters.put("group", "select:admin");

        new RadioRenderer().decodeGroup(context, radio, new RadioRenderer.Group(context, "group"));

        assertEquals(RenderKitUtils.NO_VALUE, radio.getSubmittedValue());
    }

    @Test
    void disabledItemOfGroupRadioIsRenderedDisabled() {
        HtmlSelectOneRadio radio = new HtmlSelectOneRadio();

        assertTrue(RadioRenderer.isGroupInputDisabled(radio, new SelectItem("admin", "admin", null, true)));
        assertFalse(RadioRenderer.isGroupInputDisabled(radio, new SelectItem("user")));
    }

    @Test
    void checkboxOrRadioItemOfDisabledGroupIsRenderedDisabled() {
        SelectItem item = new SelectItem("root", "Root");
        SelectItem rendered = SelectManyCheckboxListRenderer.disabledWithinGroup(new SelectItemGroup("group", null, true, new SelectItem[] { item }), item);

        assertTrue(rendered.isDisabled());
        assertEquals("root", rendered.getValue());
        assertEquals("Root", rendered.getLabel());
        assertSame(item, SelectManyCheckboxListRenderer.disabledWithinGroup(new SelectItemGroup("group", null, false, new SelectItem[] { item }), item));
    }

    @Test
    void componentDisabledByAttributeWithClientBehaviorsIsDisabledOrReadonly() {
        HtmlPanelGroup panel = new HtmlPanelGroup();
        panel.getAttributes().put("disabled", true);
        when(externalContext.getApplicationMap()).thenReturn(new HashMap<>());

        try (MockedStatic<FacesContext> currentInstance = mockStatic(FacesContext.class)) {
            currentInstance.when(FacesContext::getCurrentInstance).thenReturn(context);
            panel.addClientBehavior("click", new AjaxBehavior());
        }

        assertTrue(new GroupRenderer().isDisabledOrReadonly(panel));
    }

    @Test
    void componentWithoutClientBehaviorsIsNotCheckedForDisabledAttribute() {
        HtmlPanelGroup panel = new HtmlPanelGroup();
        panel.getAttributes().put("disabled", true);

        assertFalse(new GroupRenderer().isDisabledOrReadonly(panel));
    }

    @Test
    void fileIsNotDecodedFromRequestWhichIsNotMultipart() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(externalContext.getRequest()).thenReturn(request);
        when(externalContext.getRequestContentType()).thenReturn("application/x-www-form-urlencoded");
        HtmlInputFile file = new HtmlInputFile();
        file.setId("file");

        newFileRenderer().decode(context, file);

        verify(request, never()).getParts();
    }

    @Test
    void fileIsDecodedFromMultipartRequest() throws Exception {
        HttpServletRequest request = mockMultipartRequest();
        HtmlInputFile file = new HtmlInputFile();
        file.setId("file");

        newFileRenderer().decode(context, file);

        verify(request).getParts();
    }

    @Test
    void fileIsNotDecodedFromRequestParameterOfMultipartRequest() throws Exception {
        mockMultipartRequest();
        requestParameters.put("file", "file");
        HtmlInputFile file = new HtmlInputFile();
        file.setId("file");

        newFileRenderer().decode(context, file);

        assertNull(file.getSubmittedValue());
    }

    private HttpServletRequest mockMultipartRequest() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParts()).thenReturn(List.of());
        when(externalContext.getRequest()).thenReturn(request);
        when(externalContext.getRequestContentType()).thenReturn("multipart/form-data; boundary=x");
        return request;
    }

    private FileRenderer newFileRenderer() {
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(externalContext.getContext()).thenReturn(servletContext);

        try (MockedStatic<FacesContext> currentInstance = mockStatic(FacesContext.class)) {
            currentInstance.when(FacesContext::getCurrentInstance).thenReturn(context);
            return new FileRenderer();
        }
    }

    private Object decodeSelectOne(String submittedValue) {
        HtmlSelectOneMenu select = select(new HtmlSelectOneMenu());
        requestParameters.put("select", submittedValue);

        new MenuRenderer().decode(context, select);

        return select.getSubmittedValue();
    }

    private static <S extends UIInput> S select(S select) {
        select.setId("select");
        select.setConverter(new IntegerOrStringConverter());
        UISelectItems items = new UISelectItems();
        items.setValue(
            List.of(
                new SelectItem("user"),
                new SelectItem(2, "two", null, true),
                new SelectItemGroup("group", null, false, new SelectItem[] { new SelectItem("admin", "admin", null, true) }),
                new SelectItemGroup("disabled group", null, true, new SelectItem[] { new SelectItem("root") })
            )
        );
        select.getChildren().add(items);
        return select;
    }

    private static class IntegerOrStringConverter implements Converter<Object> {

        @Override
        public Object getAsObject(FacesContext context, UIComponent component, String value) {
            return value.chars().allMatch(Character::isDigit) ? Integer.valueOf(value) : value;
        }

        @Override
        public String getAsString(FacesContext context, UIComponent component, Object value) {
            return String.valueOf(value);
        }

    }

}
