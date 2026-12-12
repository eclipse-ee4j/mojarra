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
package org.glassfish.mojarra.facelets.tag.jstl.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.el.PropertyNotFoundException;
import jakarta.el.StandardELContext;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.Location;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.FaceletHandler;
import jakarta.faces.view.facelets.Tag;
import jakarta.faces.view.facelets.TagAttribute;
import jakarta.faces.view.facelets.TagConfig;
import jakarta.faces.view.facelets.TagException;

import org.glassfish.expressly.ExpressionFactoryImpl;
import org.glassfish.mojarra.facelets.tag.BuildTimeDecisions;
import org.glassfish.mojarra.facelets.tag.TagAttributeImpl;
import org.glassfish.mojarra.facelets.tag.TagAttributesImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * <code>c:set</code> with a <code>scope</code> puts the value in that scope under the name <code>var</code> evaluates to, as a name only: the names it is given
 * are never evaluated as expressions. A scope that is not a name or a path of names is rejected. The build is reproduced only while the scope the name resolves
 * to still holds the value.
 */
class SetHandlerScopeTest {

    private static final Location LOCATION = new Location("/page.xhtml", 1, 1);
    private static final String PAYLOAD = "x[probe.hit()]";

    private final ExpressionFactoryImpl expressionFactory = new ExpressionFactoryImpl();
    private final StandardELContext elContext = new StandardELContext(expressionFactory);
    private final Map<String, Object> requestScope = new HashMap<>();
    private final Map<String, Object> param = new HashMap<>();
    private final Probe probe = new Probe();
    private FacesContext facesContext;
    private FaceletContext faceletContext;

    public static class Probe {

        private int hits;

        public String hit() {
            hits++;
            return "hit";
        }

    }

    public static class Bean {

        private int count;

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }

    }

    @BeforeEach
    void setUp() {
        facesContext = mock(FacesContext.class);
        when(facesContext.getAttributes()).thenReturn(new HashMap<>());
        when(facesContext.getELContext()).thenReturn(elContext);
        faceletContext = mock(FaceletContext.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(facesContext).when(faceletContext).getFacesContext();
        doReturn(expressionFactory).when(faceletContext).getExpressionFactory();
        doReturn(elContext.getELResolver()).when(faceletContext).getELResolver();
        doReturn(elContext.getVariableMapper()).when(faceletContext).getVariableMapper();
        doReturn(elContext.getFunctionMapper()).when(faceletContext).getFunctionMapper();
        defineVariable("requestScope", requestScope);
        defineVariable("param", param);
        defineVariable("probe", probe);
        requestScope.put("x", new HashMap<>());
    }

    @Test
    void valueIsPutInTheScopeUnderTheNameOfVar() throws Exception {
        applySet(attribute("var", "v"), attribute("value", "1"), attribute("scope", "request"));

        assertEquals("1", requestScope.get("v"));
    }

    @Test
    void valueIsPutInAScopeNamedByAVariable() throws Exception {
        Map<String, Object> custom = new HashMap<>();
        defineVariable("custom", custom);

        applySet(attribute("var", "v"), attribute("value", "1"), attribute("scope", "custom"));

        assertEquals("1", custom.get("v"));
    }

    @Test
    void valueIsPutInAScopeNamedByAPathOfNames() throws Exception {
        Map<String, Object> now = new HashMap<>();
        defineVariable("flash", Map.of("now", now));

        applySet(attribute("var", "v"), attribute("value", "1"), attribute("scope", "flash.now"));

        assertEquals("1", now.get("v"));
    }

    @Test
    void valueIsConvertedToTheTypeOfThePropertyOfABeanScope() throws Exception {
        Bean bean = new Bean();
        defineVariable("bean", bean);

        applySet(attribute("var", "count"), attribute("value", "5"), attribute("scope", "bean"));

        assertEquals(5, bean.getCount());
    }

    @Test
    void nameOfVarWithADotIsOneName() throws Exception {
        applySet(attribute("var", "a.b"), attribute("value", "1"), attribute("scope", "request"));

        assertEquals("1", requestScope.get("a.b"));
    }

    @Test
    void nameOfVarIsNeverEvaluated() throws Exception {
        param.put("v", PAYLOAD);

        applySet(attribute("var", "#{param.v}"), attribute("value", "1"), attribute("scope", "request"));

        assertEquals("1", requestScope.get(PAYLOAD));
        assertEquals(0, probe.hits);
    }

    @Test
    void scopeThatIsNotANameIsRejectedWithoutBeingEvaluated() {
        param.put("s", "requestScope[probe.hit()]");

        assertThrows(TagException.class, () -> applySet(attribute("var", "v"), attribute("value", "1"), attribute("scope", "#{param.s}")));
        assertEquals(0, probe.hits);
    }

    @Test
    void scopeThatResolvesToNothingIsRejected() {
        assertThrows(PropertyNotFoundException.class, () -> applySet(attribute("var", "v"), attribute("value", "1"), attribute("scope", "unknown")));
    }

    @Test
    void buildIsReproducedOnlyWhileTheScopeTheNameResolvesToHoldsTheValue() throws Exception {
        AtomicReference<Map<String, Object>> current = new AtomicReference<>(new HashMap<>());
        defineVariable("current", current);
        elContext.getVariableMapper().setVariable("custom", expressionFactory.createValueExpression(elContext, "#{current.get()}", Object.class));
        UIViewRoot view = new UIViewRoot();

        BuildTimeDecisions previous = BuildTimeDecisions.begin(facesContext, view);
        applySet(view, attribute("var", "v"), attribute("value", "1"), attribute("scope", "custom"));
        BuildTimeDecisions.end(facesContext, previous);

        assertTrue(BuildTimeDecisions.reproducesBuild(facesContext, view));

        current.set(new HashMap<>());

        assertFalse(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    @Test
    void buildIsNotReproducedOnceTheScopeTheNameResolvesToIsGone() throws Exception {
        AtomicReference<Map<String, Object>> current = new AtomicReference<>(new HashMap<>());
        defineVariable("current", current);
        elContext.getVariableMapper().setVariable("custom", expressionFactory.createValueExpression(elContext, "#{current.get()}", Object.class));
        UIViewRoot view = new UIViewRoot();

        BuildTimeDecisions previous = BuildTimeDecisions.begin(facesContext, view);
        applySet(view, attribute("var", "v"), attribute("value", "1"), attribute("scope", "custom"));
        BuildTimeDecisions.end(facesContext, previous);
        current.set(null);

        assertFalse(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    private void defineVariable(String name, Object value) {
        elContext.getVariableMapper().setVariable(name, expressionFactory.createValueExpression(value, Object.class));
    }

    private static TagAttribute attribute(String name, String value) {
        return new TagAttributeImpl(LOCATION, "", name, name, value);
    }

    private void applySet(TagAttribute... attributes) throws Exception {
        applySet(new UIViewRoot(), attributes);
    }

    private void applySet(UIViewRoot view, TagAttribute... attributes) throws Exception {
        TagConfig config = mock(TagConfig.class);
        when(config.getTag()).thenReturn(new Tag(LOCATION, "jakarta.tags.core", "set", "c:set", new TagAttributesImpl(attributes)));
        when(config.getNextHandler()).thenReturn(mock(FaceletHandler.class));
        when(config.getTagId()).thenReturn("j_id1");

        new SetHandler(config).apply(faceletContext, view);
    }

}
