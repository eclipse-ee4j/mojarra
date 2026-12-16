/*
 * Copyright (c) Contributors to Eclipse Foundation.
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
package com.sun.faces.application.view;

import static com.sun.faces.RIConstants.CDI_BEAN_MANAGER;
import static com.sun.faces.application.view.ViewScopeManager.VIEW_MAP_ID;
import static java.util.Collections.emptyEnumeration;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.sun.faces.cdi.CdiUtils;

import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.PassivationCapable;
import jakarta.faces.component.TransientStateHelper;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Named;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.modifier.SyntheticState;
import net.bytebuddy.description.modifier.Visibility;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.dynamic.scaffold.TypeValidation;

/**
 * A @ViewScoped CDI bean must be put in the view map under its bean name, also when the CDI implementation creates it as
 * an instance of a synthetic subclass, as Weld does for an intercepted or decorated bean.
 *
 * https://github.com/eclipse-ee4j/mojarra/issues/6227
 */
public class ViewScopeContextManagerBeanNameTest {

    @Named("wrong")
    public static class NamedBean implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    public static class UnnamedBean implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    private MockedStatic<FacesContext> mockedStaticFacesContext;
    private FacesContext facesContext;
    private Map<String, Object> viewMap;

    @BeforeEach
    public void setup() {
        mockedStaticFacesContext = mockStatic(FacesContext.class);

        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(servletContext.getInitParameter(any())).thenReturn(null);

        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getContext()).thenReturn(servletContext);
        when(externalContext.getApplicationMap()).thenReturn(new HashMap<>());
        when(externalContext.getSessionMap()).thenReturn(new ConcurrentHashMap<>());
        when(externalContext.getSession(anyBoolean())).thenReturn(mock(HttpSession.class));

        TransientStateHelper transientStateHelper = mock(TransientStateHelper.class);
        when(transientStateHelper.getTransient(VIEW_MAP_ID)).thenReturn("view");

        viewMap = new HashMap<>();
        UIViewRoot viewRoot = mock(UIViewRoot.class);
        when(viewRoot.getTransientStateHelper()).thenReturn(transientStateHelper);
        when(viewRoot.getViewMap(anyBoolean())).thenReturn(viewMap);

        Map<Object, Object> attributes = new HashMap<>();
        attributes.put(CDI_BEAN_MANAGER, mock(BeanManager.class));

        facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(attributes);
        when(facesContext.getViewRoot()).thenReturn(viewRoot);
        mockedStaticFacesContext.when(FacesContext::getCurrentInstance).thenReturn(facesContext);
    }

    @AfterEach
    public void teardown() {
        mockedStaticFacesContext.close();
    }

    @Test
    public void interceptedNamedBeanIsPutInViewMapUnderItsName() throws Exception {
        assertBeanIsPutInViewMapUnder("wrong", mockBean(NamedBean.class, "wrong"), newInterceptedInstance(NamedBean.class));
    }

    @Test
    public void interceptedUnnamedBeanIsPutInViewMapUnderItsDefaultName() throws Exception {
        assertBeanIsPutInViewMapUnder("unnamedBean", mockBean(UnnamedBean.class, null), newInterceptedInstance(UnnamedBean.class));
    }

    @Test
    public void interceptedInstanceOfContextualWhichIsNoBeanIsPutInViewMapUnderDefaultNameOfItsBeanClass() throws Exception {
        Contextual<Object> contextual = mock(Contextual.class, withSettings().extraInterfaces(PassivationCapable.class));
        assertBeanIsPutInViewMapUnder("unnamedBean", contextual, newInterceptedInstance(UnnamedBean.class));
    }

    @Test
    public void defaultBeanNameLowersFirstCodePoint() {
        assertEquals("unnamedBean", CdiUtils.getDefaultBeanName(UnnamedBean.class));
        assertEquals("𐐨bc", CdiUtils.getDefaultBeanName(newClass("𐐀bc"))); // DESERET CAPITAL LETTER LONG I, a supplementary character.
    }

    @SuppressWarnings("unchecked")
    private void assertBeanIsPutInViewMapUnder(String expectedName, Contextual<Object> contextual, Object instance) {
        when(((PassivationCapable) contextual).getId()).thenReturn("bean");
        when(contextual.create(any())).thenReturn(instance);
        ViewScopeContextManager contextManager = new ViewScopeContextManager();

        contextManager.createBean(facesContext, contextual, mock(CreationalContext.class));

        assertTrue(viewMap.containsKey(expectedName), "@ViewScoped bean must be in view map under " + expectedName + ", but view map is " + viewMap);
        assertSame(instance, viewMap.get(expectedName));
        assertSame(instance, contextManager.getBean(facesContext, contextual));
    }

    @SuppressWarnings("unchecked")
    private static Bean<Object> mockBean(Class<?> beanClass, String name) {
        Bean<Object> bean = mock(Bean.class, withSettings().extraInterfaces(PassivationCapable.class));
        when(bean.getName()).thenReturn(name);
        when(bean.getBeanClass()).thenAnswer(invocation -> beanClass);
        return bean;
    }

    /**
     * Creates an instance of a synthetic subclass of the given bean class, named as Weld names the subclass it generates
     * for an intercepted or decorated bean.
     */
    private static Object newInterceptedInstance(Class<?> beanClass) throws Exception {
        Class<?> subclass = new ByteBuddy()
            .subclass(beanClass)
            .name(beanClass.getName() + "$Proxy$_$$_WeldSubclass")
            .modifiers(Visibility.PUBLIC, SyntheticState.SYNTHETIC)
            .make()
            .load(beanClass.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
            .getLoaded();

        assertTrue(subclass.isSynthetic());
        return subclass.getDeclaredConstructor().newInstance();
    }

    private static Class<?> newClass(String simpleName) {
        return new ByteBuddy()
            .with(TypeValidation.DISABLED) // its own check looks at chars rather than code points, while the JVM accepts the name.
            .subclass(Object.class)
            .name(ViewScopeContextManagerBeanNameTest.class.getPackageName() + "." + simpleName)
            .make()
            .load(ViewScopeContextManagerBeanNameTest.class.getClassLoader(), ClassLoadingStrategy.Default.WRAPPER)
            .getLoaded();
    }
}
