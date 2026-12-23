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

package org.glassfish.mojarra.ext.component;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.Serializable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Set;

import jakarta.annotation.PostConstruct;
import jakarta.decorator.Decorator;
import jakarta.decorator.Delegate;
import jakarta.el.ValueExpression;
import jakarta.el.ValueReference;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.spi.Context;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.Typed;
import jakarta.enterprise.inject.UnproxyableResolutionException;
import jakarta.enterprise.inject.Vetoed;
import jakarta.enterprise.inject.se.SeContainer;
import jakarta.enterprise.inject.se.SeContainerInitializer;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.el.ELAwareBeanManager;
import jakarta.faces.FactoryFinder;
import jakarta.faces.component.UIForm;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.validator.ValidatorException;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InterceptorBinding;
import jakarta.interceptor.InvocationContext;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.glassfish.mojarra.mock.MockRenderKit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.modifier.SyntheticState;
import net.bytebuddy.description.modifier.Visibility;

/**
 * {@code f:validateWholeBean} on a normal scoped CDI bean, which the EL resolves to a client proxy. CDI leaves all methods of {@link Object} but
 * {@code toString()} undefined on it, so the proxy of this test delegates {@code equals()} to the contextual instance and is therefore not equal to itself.
 */
class WholeBeanValidatorTest extends JUnitFacesTestCaseBase {

    private static final int LIMIT = 10;

    private final Range instance = new Range();
    private final ELAwareBeanManager beanManager = mock(ELAwareBeanManager.class);

    @BeforeEach
    void setUpView() {
        FactoryFinder.setFactory(FactoryFinder.VISIT_CONTEXT_FACTORY, "org.glassfish.mojarra.component.visit.VisitContextFactoryImpl");
        RenderKitFactory renderKitFactory = (RenderKitFactory) FactoryFinder.getFactory(FactoryFinder.RENDER_KIT_FACTORY);
        renderKitFactory.addRenderKit(RenderKitFactory.HTML_BASIC_RENDER_KIT, new MockRenderKit());
        UIViewRoot root = new UIViewRoot();
        root.setRenderKitId(RenderKitFactory.HTML_BASIC_RENDER_KIT);
        facesContext.setViewRoot(root);
        facesContext.getAttributes().put(RIConstants.CDI_BEAN_MANAGER, beanManager);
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

    /**
     * The contextual instance of an intercepted bean may be an instance of a generated subclass without state of its own.
     */
    @Test
    void aBeanIsValidatedWithTheStateOfTheInstanceToWhichItsContextualInstanceDelegates() throws Exception {
        LimitedRange delegate = new LimitedRange();
        delegate.limit = 3;
        Class<? extends LimitedRange> generatedClass = new ByteBuddy().subclass(LimitedRange.class).modifiers(Visibility.PUBLIC, SyntheticState.SYNTHETIC)
            .defineField("delegate", LimitedRange.class, Visibility.PUBLIC).make().load(getClass().getClassLoader()).getLoaded();
        LimitedRange generated = generatedClass.getConstructor().newInstance();
        generatedClass.getField("delegate").set(generated, delegate);
        Range proxy = clientProxy(LimitedRange.class, generated);

        assertDoesNotThrow(() -> validate(proxy, 2, 3));
        assertThrows(ValidatorException.class, () -> validate(proxy, 2, 4));
        assertEquals(0, delegate.getMax());
    }

    @Test
    void anUnproxyableBeanDoesNotPreventTheValidation() {
        clientProxy();
        when(beanManager.getReference(any(), any(), any())).thenThrow(new UnproxyableResolutionException());

        assertThrows(ValidatorException.class, () -> validate(instance, 3, 2));
    }

    @Test
    void noClientProxyIsObtainedOfABeanOfAnotherType() {
        clientProxy(LimitedRange.class, new LimitedRange(), LimitedRange.class);

        assertThrows(ValidatorException.class, () -> validate(instance, 3, 2));
        verify(beanManager, never()).getReference(any(), any(), any());
    }

    @Test
    void anInvalidPlainBeanIsRejectedAndNotModified() {
        assertThrows(ValidatorException.class, () -> validate(instance, 3, 2));

        assertEquals(0, instance.min);
        assertEquals(0, instance.max);
    }

    /**
     * The value expression of an input can have a null base as well, such as <code>#{foo}</code>.
     */
    @Test
    void aNullBeanIsNotValidated() {
        assertDoesNotThrow(() -> validate(null, 3, 2));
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

    @ParameterizedTest
    @ValueSource(
        strings = { "scopedRange", "typedRange", "interceptedRange", "decoratedRange", "producedRange", "producedInterface", "producedGeneric",
            "producedSubclass" }
    )
    void aBeanOfACdiContainerIsValidatedWithItsOwnStateAndNotModified(String name) {
        try (SeContainer container = startContainer()) {
            BeanManager containerBeanManager = container.getBeanManager();
            Bean<?> bean = containerBeanManager.resolve(containerBeanManager.getBeans(name));
            Bounds proxy = (Bounds) containerBeanManager.getReference(bean, Object.class, containerBeanManager.createCreationalContext(bean));

            assertDoesNotThrow(() -> validate(proxy, 2, LIMIT));
            assertThrows(ValidatorException.class, () -> validate(proxy, 3, 2));
            assertThrows(ValidatorException.class, () -> validate(proxy, 2, LIMIT + 1));

            assertEquals(0, proxy.getMin());
            assertEquals(0, proxy.getMax());
        }
    }

    private SeContainer startContainer() {
        SeContainer container = SeContainerInitializer.newInstance().disableDiscovery()
            .enableInterceptors(TracedInterceptor.class).enableDecorators(BoundsDecorator.class)
            .addBeanClasses(
                ObjectTypedBean.class, ScopedRange.class, TypedRange.class, InterceptedRange.class, DecoratedRange.class, RangeProducer.class,
                SubclassProducer.class, TracedInterceptor.class, BoundsDecorator.class
            )
            .initialize();
        facesContext.getAttributes().put(RIConstants.CDI_BEAN_MANAGER, mock(ELAwareBeanManager.class, delegatesTo(container.getBeanManager())));
        return container;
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
        return clientProxy(Range.class, instance);
    }

    private Range clientProxy(Class<?> beanClass, Range contextualInstance) {
        return clientProxy(beanClass, contextualInstance, Range.class);
    }

    private Range clientProxy(Class<?> beanClass, Range contextualInstance, Class<?> beanType) {
        Range proxy = new RangeClientProxy(contextualInstance);
        Bean<?> bean = mock(Bean.class);
        Context context = mock(Context.class);
        doReturn(beanClass).when(bean).getBeanClass();
        doReturn(Set.of(beanType, Object.class)).when(bean).getTypes();
        doReturn(RequestScoped.class).when(bean).getScope();
        when(beanManager.getBeans(eq(Object.class), any())).thenReturn(Set.of(bean));
        when(beanManager.isNormalScope(RequestScoped.class)).thenReturn(true);
        when(beanManager.getContext(RequestScoped.class)).thenReturn(context);
        when(beanManager.getReference(eq(bean), any(), any())).thenReturn(proxy);
        when(context.isActive()).thenReturn(true);
        doReturn(contextualInstance).when(context).get(eq(bean), any());
        return proxy;
    }

    public interface Bounds {

        int getMin();

        int getMax();

    }

    @ValidRange
    public static class Range implements Bounds, Serializable {

        private static final long serialVersionUID = 1L;

        private int min;
        private int max;

        @Override
        public int getMin() {
            return min;
        }

        public void setMin(int min) {
            this.min = min;
        }

        @Override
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

        protected int limit;

        @Override
        boolean isValid() {
            return super.isValid() && getMax() <= limit;
        }

    }

    public abstract static class ContainerRange extends LimitedRange {

        private static final long serialVersionUID = 1L;

        @PostConstruct
        public void init() {
            limit = LIMIT;
        }

    }

    @Named("scopedRange")
    @ApplicationScoped
    public static class ScopedRange extends ContainerRange {

        private static final long serialVersionUID = 1L;

    }

    @ApplicationScoped
    @Typed
    public static class ObjectTypedBean {

    }

    @Named("typedRange")
    @Typed(Bounds.class)
    @ApplicationScoped
    public static class TypedRange extends ContainerRange {

        private static final long serialVersionUID = 1L;

    }

    @Named("decoratedRange")
    @ApplicationScoped
    public static class DecoratedRange extends ContainerRange {

        private static final long serialVersionUID = 1L;

    }

    @Decorator
    public abstract static class BoundsDecorator implements Bounds, Serializable {

        private static final long serialVersionUID = 1L;

        @Inject
        @Delegate
        @Named("decoratedRange")
        private Bounds delegate;

        @Override
        public int getMax() {
            return delegate.getMax();
        }

    }

    /**
     * The private {@code readObject()} is not accessible to the subclass which Weld generates for the interceptor.
     */
    @Named("interceptedRange")
    @Traced
    @ApplicationScoped
    public static class InterceptedRange extends ContainerRange {

        private static final long serialVersionUID = 1L;

        private void readObject(ObjectInputStream input) throws IOException, ClassNotFoundException {
            input.defaultReadObject();
        }

    }

    @Vetoed
    public static class ProducedRange<T> extends ContainerRange {

        private static final long serialVersionUID = 1L;

        static <T> ProducedRange<T> create() {
            ProducedRange<T> range = new ProducedRange<>();
            range.init();
            return range;
        }

    }

    @ApplicationScoped
    public static class RangeProducer {

        @Produces
        @Named("producedRange")
        @ApplicationScoped
        public ContainerRange produceClass() {
            return ProducedRange.create();
        }

        @Produces
        @Named("producedInterface")
        @ApplicationScoped
        public Bounds produceInterface() {
            return ProducedRange.create();
        }

        @Produces
        @Named("producedGeneric")
        @ApplicationScoped
        public ProducedRange<String> produceGeneric() {
            return ProducedRange.create();
        }

    }

    /**
     * The bean class of a producer method is its declaring class, which is here the superclass of the produced instance.
     */
    @Dependent
    public static class SubclassProducer extends Range {

        private static final long serialVersionUID = 1L;

        @Produces
        @Named("producedSubclass")
        @ApplicationScoped
        public static SubclassProducer produce() {
            return new ProducedSubclass();
        }

    }

    @Vetoed
    public static class ProducedSubclass extends SubclassProducer {

        private static final long serialVersionUID = 1L;

        @Override
        boolean isValid() {
            return super.isValid() && getMax() <= LIMIT;
        }

    }

    @InterceptorBinding
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Traced {
    }

    @Traced
    @Interceptor
    public static class TracedInterceptor implements Serializable {

        private static final long serialVersionUID = 1L;

        @AroundInvoke
        public Object proceed(InvocationContext context) throws Exception {
            return context.proceed();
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
