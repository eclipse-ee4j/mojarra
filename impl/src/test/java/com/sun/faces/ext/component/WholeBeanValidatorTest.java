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

package com.sun.faces.ext.component;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.Serializable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Set;

import com.sun.faces.RIConstants;
import com.sun.faces.junit.JUnitFacesTestCaseBase;
import com.sun.faces.mock.MockRenderKit;

import jakarta.el.ValueExpression;
import jakarta.el.ValueReference;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.spi.Context;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.faces.FactoryFinder;
import jakarta.faces.component.UIForm;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.validator.ValidatorException;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * {@code f:validateWholeBean} on a normal scoped CDI bean, which the EL resolves to a client proxy. CDI leaves all methods
 * of {@link Object} but {@code toString()} undefined on it, so the proxy of this test delegates {@code equals()} to the
 * contextual instance and is therefore not equal to itself.
 */
class WholeBeanValidatorTest extends JUnitFacesTestCaseBase {

    private final Range instance = new Range();
    private final BeanManager beanManager = mock(BeanManager.class);

    @BeforeEach
    void setUpView() {
        FactoryFinder.setFactory(FactoryFinder.VISIT_CONTEXT_FACTORY, "com.sun.faces.component.visit.VisitContextFactoryImpl");
        RenderKitFactory renderKitFactory = (RenderKitFactory) FactoryFinder.getFactory(FactoryFinder.RENDER_KIT_FACTORY);
        renderKitFactory.addRenderKit(RenderKitFactory.HTML_BASIC_RENDER_KIT, new MockRenderKit());
        UIViewRoot root = new UIViewRoot();
        root.setRenderKitId(RenderKitFactory.HTML_BASIC_RENDER_KIT);
        facesContext.setViewRoot(root);
        externalContext.getApplicationMap().put(RIConstants.CDI_BEAN_MANAGER, beanManager);
    }

    @Test
    void anInvalidBeanBehindAClientProxyIsRejectedAndNotModified() {
        assertThrows(ValidatorException.class, () -> validate(clientProxy(), 3, 2));

        assertEquals(0, instance.min);
        assertEquals(0, instance.max);
    }

    @Test
    void aValidBeanBehindAClientProxyIsAcceptedAndNotModified() {
        assertDoesNotThrow(() -> validate(clientProxy(), 2, 3));

        assertEquals(0, instance.min);
        assertEquals(0, instance.max);
    }

    @Test
    void anInvalidPlainBeanIsRejectedAndNotModified() {
        assertThrows(ValidatorException.class, () -> validate(instance, 3, 2));

        assertEquals(0, instance.min);
        assertEquals(0, instance.max);
    }

    /**
     * An object of a subclass of a CDI bean is no client proxy, so its own state is the one to validate.
     */
    @Test
    void anObjectOfASubclassOfACdiBeanIsNotMistakenForItsClientProxy() {
        clientProxy();
        LimitedRange limited = new LimitedRange();
        limited.limit = 1;

        assertThrows(ValidatorException.class, () -> validate(limited, 2, 3));
        assertEquals(0, limited.getMax());
    }

    private void validate(Object bean, int min, int max) {
        UIForm form = new UIForm();
        form.getChildren().add(input(bean, "min", min));
        form.getChildren().add(input(bean, "max", max));
        UIValidateWholeBean wholeBean = new UIValidateWholeBean();
        ValueExpression expression = mock(ValueExpression.class);
        when(expression.getValue(any())).thenReturn(bean);
        wholeBean.setValueExpression("value", expression);
        form.getChildren().add(wholeBean);

        new WholeBeanValidator().validate(facesContext, wholeBean, null);
    }

    private static UIInput input(Object bean, String property, int value) {
        ValueExpression expression = mock(ValueExpression.class);
        when(expression.getValueReference(any())).thenReturn(new ValueReference(bean, property));
        UIInput input = new UIInput();
        input.setId(property);
        input.setValueExpression("value", expression);
        input.setValue(value);
        return input;
    }

    private Range clientProxy() {
        Range proxy = new RangeClientProxy(instance);
        Bean<?> bean = mock(Bean.class);
        Context context = mock(Context.class);
        doReturn(Range.class).when(bean).getBeanClass();
        doReturn(RequestScoped.class).when(bean).getScope();
        when(beanManager.getBeans(eq(Range.class), any())).thenReturn(Set.of(bean));
        when(beanManager.isNormalScope(RequestScoped.class)).thenReturn(true);
        when(beanManager.getContext(RequestScoped.class)).thenReturn(context);
        when(beanManager.getReference(eq(bean), any(), any())).thenReturn(proxy);
        when(context.isActive()).thenReturn(true);
        doReturn(instance).when(context).get(bean);
        return proxy;
    }

    @ValidRange
    public static class Range implements Serializable {
        private static final long serialVersionUID = 1L;

        private int min;
        private int max;

        public int getMin() {
            return min;
        }

        public void setMin(int min) {
            this.min = min;
        }

        public int getMax() {
            return max;
        }

        public void setMax(int max) {
            this.max = max;
        }

        boolean isValid() {
            return min <= max;
        }
    }

    public static class LimitedRange extends Range {
        private static final long serialVersionUID = 1L;

        private int limit;

        @Override
        boolean isValid() {
            return super.isValid() && getMax() <= limit;
        }
    }

    public static class RangeClientProxy extends Range {
        private static final long serialVersionUID = 1L;

        private static RangeClientProxy current;

        private final transient Range contextualInstance;

        RangeClientProxy(Range contextualInstance) {
            this.contextualInstance = contextualInstance;
            current = this;
        }

        @Override
        public int getMin() {
            return contextualInstance.getMin();
        }

        @Override
        public void setMin(int min) {
            contextualInstance.setMin(min);
        }

        @Override
        public int getMax() {
            return contextualInstance.getMax();
        }

        @Override
        public void setMax(int max) {
            contextualInstance.setMax(max);
        }

        @Override
        boolean isValid() {
            return contextualInstance.isValid();
        }

        @Override
        public boolean equals(Object other) {
            return contextualInstance.equals(other);
        }

        @Override
        public int hashCode() {
            return contextualInstance.hashCode();
        }

        private Object readResolve() {
            return current;
        }
    }

    @Constraint(validatedBy = RangeValidator.class)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface ValidRange {
        String message() default "min must not be greater than max";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    public static class RangeValidator implements ConstraintValidator<ValidRange, Range> {
        @Override
        public boolean isValid(Range range, ConstraintValidatorContext context) {
            return range.isValid();
        }
    }
}
