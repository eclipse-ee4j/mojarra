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

package org.glassfish.mojarra.application.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.beans.BeanInfo;
import java.beans.PropertyDescriptor;
import java.beans.SimpleBeanInfo;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;

import jakarta.el.ELContext;
import jakarta.el.ExpressionFactory;
import jakarta.el.MethodExpression;
import jakarta.el.ValueExpression;
import jakarta.faces.application.Application;
import jakarta.faces.application.Resource;
import jakarta.faces.component.NamingContainer;
import jakarta.faces.component.UICommand;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIOutput;
import jakarta.faces.context.FacesContext;

import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.junit.jupiter.api.Test;

/**
 * A method expression goes to the composite component itself when the target has its ID, and the component inside it with that ID does not have the type which
 * the method expression needs.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6253">issue 6253</a>
 */
class RetargetMethodExpressionToCompositeComponentTest extends JUnitFacesTestCaseBase {

    private static final String ATTRIBUTE_NAME = "custom";
    private static final String EXPRESSION = "#{bean.action}";

    private static class CompositeCommand extends UICommand implements NamingContainer {
    }

    @Test
    void innerComponentWithSameIdIsNoActionSource() throws Exception {
        CompositeCommand compositeComponent = new CompositeCommand();
        compositeComponent.setId(ATTRIBUTE_NAME);
        UIOutput output = new UIOutput();
        output.setId(ATTRIBUTE_NAME);
        compositeComponent.getChildren().add(output);
        compositeComponent.getAttributes().put(UIComponent.BEANINFO_KEY, beanInfo());
        compositeComponent.getAttributes().put(Resource.COMPONENT_RESOURCE_KEY, mock(Resource.class));
        compositeComponent.setValueExpression(ATTRIBUTE_NAME, expression(EXPRESSION));
        compositeComponent.pushComponentToEL(facesContext, compositeComponent);

        strategy().retargetMethodExpressions(context(), compositeComponent);

        assertEquals(EXPRESSION, compositeComponent.getActionExpression().getExpressionString());
    }

    private static BeanInfo beanInfo() throws Exception {
        PropertyDescriptor attribute = new PropertyDescriptor(ATTRIBUTE_NAME, null, null);
        attribute.setValue("targetAttributeName", expression("action"));
        attribute.setValue("method-signature", expression("java.lang.String action()"));
        return new SimpleBeanInfo() {

            @Override
            public PropertyDescriptor[] getPropertyDescriptors() {
                return new PropertyDescriptor[] { attribute };
            }

        };
    }

    private static ValueExpression expression(String value) {
        ValueExpression expression = mock(ValueExpression.class);
        when(expression.getValue(any())).thenReturn(value);
        when(expression.getExpressionString()).thenReturn(value);
        return expression;
    }

    private FacesContext context() {
        MethodExpression methodExpression = mock(MethodExpression.class);
        when(methodExpression.getExpressionString()).thenReturn(EXPRESSION);
        ExpressionFactory expressionFactory = mock(ExpressionFactory.class);
        when(expressionFactory.createMethodExpression(any(), any(), any(), any())).thenReturn(methodExpression);
        Application application = mock(Application.class);
        when(application.getExpressionFactory()).thenReturn(expressionFactory);
        FacesContext context = mock(FacesContext.class);
        when(context.getApplication()).thenReturn(application);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getELContext()).thenReturn(mock(ELContext.class));
        return context;
    }

    private static FaceletViewHandlingStrategy strategy() throws Exception {
        FaceletViewHandlingStrategy strategy = mock(FaceletViewHandlingStrategy.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        Field field = FaceletViewHandlingStrategy.class.getDeclaredField("retargetHandlerManager");
        field.setAccessible(true);
        Constructor<?> constructor = field.getType().getDeclaredConstructor();
        constructor.setAccessible(true);
        field.set(strategy, constructor.newInstance());
        return strategy;
    }

}
