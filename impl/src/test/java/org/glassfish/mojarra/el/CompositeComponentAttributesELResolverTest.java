/*
 * Copyright (c) 2022, 2026 Contributors to the Eclipse Foundation.
 * Copyright (c) 1997, 2020 Oracle and/or its affiliates. All rights reserved.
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

package org.glassfish.mojarra.el;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.beans.BeanDescriptor;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import jakarta.el.ELContext;
import jakarta.el.ValueExpression;
import jakarta.faces.application.Resource;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIPanel;
import jakarta.faces.context.FacesContext;
import jakarta.faces.el.CompositeComponentExpressionHolder;

import org.glassfish.mojarra.facelets.tag.composite.CompositeComponentBeanInfo;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * The JUnit tests for the CompositeComponentAttributesELResolver class.
 *
 * @author Manfred Riem (manfred.riem@oracle.com)
 */
public class CompositeComponentAttributesELResolverTest {

    /**
     * Test issue #2508.
     */
    @SuppressWarnings("unchecked")
    @Test
    public void testGetValue() throws Exception {
        ELContext elContext1 = Mockito.mock(ELContext.class);
        FacesContext facesContext1 = Mockito.mock(FacesContext.class);
        ELContext elContext2 = Mockito.mock(ELContext.class);
        FacesContext facesContext2 = Mockito.mock(FacesContext.class);

        HashMap<Object, Object> ctxAttributes1 = new HashMap<Object, Object>();
        UIPanel composite = new UIPanel();
        CompositeComponentBeanInfo compositeBeanInfo = new CompositeComponentBeanInfo();
        BeanDescriptor beanDescriptor = new BeanDescriptor(composite.getClass());
        compositeBeanInfo.setBeanDescriptor(beanDescriptor);
        composite.getAttributes().put(Resource.COMPONENT_RESOURCE_KEY, "dummy");
        composite.getAttributes().put(UIComponent.BEANINFO_KEY, compositeBeanInfo);
        String property = "attrs";

        when(elContext1.getContext(FacesContext.class)).thenReturn(facesContext1);
        when(facesContext1.getAttributes()).thenReturn(ctxAttributes1);
        when(elContext2.getContext(FacesContext.class)).thenReturn(facesContext2);
        when(facesContext2.getAttributes()).thenReturn(ctxAttributes1);

        CompositeComponentAttributesELResolver elResolver = new CompositeComponentAttributesELResolver();
        Map<String, Object> evalMap1 = (Map<String, Object>) elResolver.getValue(elContext1, composite, property);
        assertNotNull(evalMap1);
        Map<String, Object> evalMap2 = (Map<String, Object>) elResolver.getValue(elContext2, composite, property);
        assertNotNull(evalMap2);

        Field ctxField1 = evalMap1.getClass().getDeclaredField("ctx");
        ctxField1.setAccessible(true);
        Field ctxField2 = evalMap2.getClass().getDeclaredField("ctx");
        ctxField2.setAccessible(true);

        assertTrue(evalMap1 == evalMap2);
        assertTrue(facesContext1 != ctxField1.get(evalMap1));
        assertTrue(facesContext2 == ctxField1.get(evalMap1));
        assertTrue(facesContext1 != ctxField2.get(evalMap2));
        assertTrue(facesContext2 == ctxField2.get(evalMap2));
    }

    /**
     * The key <code>class</code> stands for the <code>styleClass</code> attribute, in every operation the attributes map supports.
     */
    @SuppressWarnings("unchecked")
    @Test
    void classIsAnAliasOfStyleClass() {
        ELContext elContext = Mockito.mock(ELContext.class);
        FacesContext facesContext = Mockito.mock(FacesContext.class);
        when(elContext.getContext(FacesContext.class)).thenReturn(facesContext);
        when(facesContext.getAttributes()).thenReturn(new HashMap<>());

        UIPanel composite = new UIPanel();
        composite.getAttributes().put(Resource.COMPONENT_RESOURCE_KEY, "dummy");
        composite.getAttributes().put(UIComponent.BEANINFO_KEY, new CompositeComponentBeanInfo());
        Map<String, Object> attrs = (Map<String, Object>) new CompositeComponentAttributesELResolver().getValue(elContext, composite, "attrs");

        assertFalse(attrs.containsKey("class"));
        assertNull(attrs.get("class"));

        composite.getAttributes().put("styleClass", "foo");
        assertTrue(attrs.containsKey("class"));
        assertEquals("foo", attrs.get("class"));

        attrs.put("class", "bar");
        assertEquals("bar", composite.getAttributes().get("styleClass"));

        ValueExpression expression = Mockito.mock(ValueExpression.class);
        composite.setValueExpression("styleClass", expression);
        assertSame(expression, ((CompositeComponentExpressionHolder) attrs).getExpression("class"));

        when(facesContext.getELContext()).thenReturn(elContext);
        attrs.put("class", "baz");
        Mockito.verify(expression).setValue(elContext, "baz");
    }

}
