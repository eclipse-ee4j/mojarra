/*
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

package jakarta.faces.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import jakarta.el.ELContext;
import jakarta.el.ELException;
import jakarta.el.ValueExpression;
import jakarta.faces.application.FacesMessage;
import jakarta.faces.context.FacesContext;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.ConverterException;
import jakarta.faces.event.ExceptionQueuedEvent;
import jakarta.faces.event.PhaseId;
import jakarta.faces.event.SystemEvent;
import jakarta.faces.event.SystemEventListener;
import jakarta.faces.event.ValueChangeEvent;
import jakarta.faces.event.ValueChangeListener;
import jakarta.faces.validator.Validator;

/**
 * <p>
 * Unit tests for {@link UIInput}.
 * </p>
 */
public class UIInputTestCase extends UIOutputTestCase {

    // ---------------------------------------------------- Overall Test Methods
    // Set up instance variables required by this test case.
    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        component = new UIInput();
        expectedFamily = UIInput.COMPONENT_FAMILY;
        expectedRendererType = "jakarta.faces.Text";
    }

    // ------------------------------------------------- Individual Test Methods
    // Test attribute-property transparency
    @Override
    @Test
    public void testAttributesTransparency() {
        super.testAttributesTransparency();
        UIInput input = (UIInput) component;

        assertEquals(input.getSubmittedValue(), input.getAttributes().get("submittedValue"));
        input.setSubmittedValue("foo");
        assertEquals("foo", input.getAttributes().get("submittedValue"));
        input.setSubmittedValue(null);
        assertNull(input.getAttributes().get("submittedValue"));
        input.getAttributes().put("submittedValue", "bar");
        assertEquals("bar", input.getSubmittedValue());
        input.getAttributes().put("submittedValue", null);
        assertNull(input.getSubmittedValue());

        input.setRequired(true);
        assertEquals(Boolean.TRUE, input.getAttributes().get("required"));
        input.setRequired(false);
        assertEquals(Boolean.FALSE, input.getAttributes().get("required"));
        input.getAttributes().put("required", Boolean.TRUE);
        assertTrue(input.isRequired());
        input.getAttributes().put("required", Boolean.FALSE);
        assertTrue(!input.isRequired());

        assertEquals(input.isValid(), true);
        assertEquals(input.isValid(), ((Boolean) component.getAttributes().get("valid")).booleanValue());
        input.setValid(false);
        assertEquals(input.isValid(), ((Boolean) component.getAttributes().get("valid")).booleanValue());
        component.getAttributes().put("valid", Boolean.TRUE);
        assertEquals(input.isValid(), ((Boolean) component.getAttributes().get("valid")).booleanValue());

    }

    // Test the compareValues() method
    @Test
    public void testCompareValues() {
        InputTestImpl input = new InputTestImpl();
        Object value1a = "foo";
        Object value1b = "foo";
        Object value2 = "bar";
        Object value3 = null;

        assertTrue(!input.compareValues(value1a, value1a));
        assertTrue(!input.compareValues(value1a, value1b));
        assertTrue(!input.compareValues(value1b, value1b));
        assertTrue(!input.compareValues(value2, value2));
        assertTrue(!input.compareValues(value3, value3));

        assertTrue(input.compareValues(value1a, value2));
        assertTrue(input.compareValues(value1a, value3));
        assertTrue(input.compareValues(value2, value3));
        assertTrue(input.compareValues(value3, value2));
    }

    // Test event queuing and broadcasting (any phase listeners)
    @Test
    public void testEventsGeneric() {
        UIInput input = (UIInput) component;
        ValueChangeEvent event = new ValueChangeEvent(input, null, null);

        // Register three listeners
        input.addValueChangeListener(new ValueChangeListenerTestImpl("AP0"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("AP1"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("AP2"));

        // Fire events and evaluate results
        ValueChangeListenerTestImpl.trace(null);
        input.broadcast(event);
        assertEquals("/AP0/AP1/AP2", ValueChangeListenerTestImpl.trace());
    }

    // Test event queuing and broadcasting (mixed phase listeners)
    @Test
    public void testEventsMixed() {
        UIInput input = (UIInput) component;
        input.setRendererType(null);
        UIViewRoot root = facesContext.getApplication().getViewHandler().createView(facesContext, null);
        root.getChildren().add(input);
        ValueChangeEvent event = null;

        // Register three listeners
        input.addValueChangeListener(new ValueChangeListenerTestImpl("ARV"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("PV"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("AP"));

        ValueChangeListenerTestImpl.trace(null);
        event = new ValueChangeEvent(input, null, null);
        event.setPhaseId(PhaseId.APPLY_REQUEST_VALUES);
        input.queueEvent(event);

        event = new ValueChangeEvent(input, null, null);
        event.setPhaseId(PhaseId.PROCESS_VALIDATIONS);
        input.queueEvent(event);

        event = new ValueChangeEvent(input, null, null);
        event.setPhaseId(PhaseId.INVOKE_APPLICATION);
        input.queueEvent(event);

        // Fire events and evaluate results
        root.processDecodes(facesContext);
        root.processValidators(facesContext);
        root.processApplication(facesContext);
        assertEquals("/ARV/PV/AP/ARV/PV/AP/ARV/PV/AP", ValueChangeListenerTestImpl.trace());
    }

    // Test listener registration and deregistration
    @Test
    public void testListeners() {
        InputTestImpl input = new InputTestImpl();

        input.addValueChangeListener(new ValueChangeListenerTestImpl("ARV0"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("ARV1"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("PV0"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("PV1"));
        input.addValueChangeListener(new ValueChangeListenerTestImpl("PV2"));

        ValueChangeListener listeners[] = input.getValueChangeListeners();
        assertEquals(5, listeners.length);
        input.removeValueChangeListener(listeners[2]);
        listeners = input.getValueChangeListeners();
        assertEquals(4, listeners.length);
    }

    // Test empty listener list
    @Test
    public void testEmptyListeners() {
        InputTestImpl input = new InputTestImpl();

        // No listeners added, should be empty
        ValueChangeListener listeners[] = input.getValueChangeListeners();
        assertEquals(0, listeners.length);
    }

    // Test a pristine UIInput instance
    @Override
    @Test
    public void testPristine() {
        super.testPristine();
        UIInput input = (UIInput) component;

        assertNull(input.getSubmittedValue());
        assertTrue(!input.isRequired());
        assertTrue(input.isValid());
        assertTrue(!input.isImmediate());
    }

    // Test setting properties to invalid values
    @Override
    @Test
    public void testPropertiesInvalid() throws Exception {
        super.testPropertiesInvalid();
        UIInput input = (UIInput) component;
    }

    // Test validation of a required field
    @Test
    public void testValidateRequired() throws Exception {
        UIViewRoot root = facesContext.getApplication().getViewHandler().createView(facesContext, null);
        root.getChildren().add(component);
        UIInput input = (UIInput) component;
        input.setRequired(true);
        checkMessages(0);

        input.setValid(true);
        input.setSubmittedValue("foo");
        input.validate(facesContext);
        checkMessages(0);
        assertTrue(input.isValid());

        input.getAttributes().put("label", "mylabel");
        input.setValid(true);
        input.setSubmittedValue("");
        input.validate(facesContext);
        checkMessages(1);
        assertTrue(!input.isValid());

        Iterator<FacesMessage> messages = facesContext.getMessages();
        while (messages.hasNext()) {
            FacesMessage message = messages.next();
            assertTrue(message.getSummary().indexOf("mylabel") >= 0);
        }

        input.setValid(true);
        input.setSubmittedValue(null);
        input.validate(facesContext);
        // awiner: this was formerly "checkMessages(2)", but a submitted
        // value of null now explicitly means _do not validate_.
        checkMessages(1);
        // awiner: And this next line flipped as well
        assertTrue(input.isValid());
    }

    @Test
    public void testGetValueChangeListeners() throws Exception {
        UIInput command = (UIInput) component;
        UIViewRoot root = facesContext.getApplication().getViewHandler().createView(facesContext, null);
        root.getChildren().add(command);

        ValueChangeListenerTestImpl ta1 = new ValueChangeListenerTestImpl("ta1"), ta2 = new ValueChangeListenerTestImpl("ta2");

        command.addValueChangeListener(ta1);
        command.addValueChangeListener(ta2);
        ValueChangeListener[] listeners = command.getValueChangeListeners();
        assertEquals(2, listeners.length);
        ValueChangeListenerTestImpl[] taListeners = (ValueChangeListenerTestImpl[]) command.getFacesListeners(ValueChangeListenerTestImpl.class);
        assertTrue(taListeners != null);
    }

    /**
     * Per the javadoc of {@link UIInput#updateModel(FacesContext)}, a failing model update queues the message with id
     * {@link UIInput#UPDATE_MESSAGE_ID}, also when the failure is an {@link ELException}, so the page shows no exception
     * message.
     */
    @Test
    public void testUpdateModelQueuesUpdateMessageForELException() {
        UIInput input = new UIInput();
        input.setRendererType(null);
        input.getAttributes().put("label", "Amount");
        ValueExpression valueExpression = mock(ValueExpression.class);
        doThrow(new ELException("outer", new ELException("Error writing [secret] on type [SomeBean]", new IllegalArgumentException("/opt/secret"))))
            .when(valueExpression).setValue(any(), any());
        input.setValueExpression("value", valueExpression);
        input.setValue("1");
        List<FacesMessage> queued = new ArrayList<>();
        SystemEventListener listener = new SystemEventListener() {
            @Override
            public void processEvent(SystemEvent event) {
                Throwable exception = ((ExceptionQueuedEvent) event).getContext().getException();
                queued.add(((UpdateModelException) exception).getFacesMessage());
            }

            @Override
            public boolean isListenerForSource(Object source) {
                return true;
            }
        };
        facesContext.getApplication().subscribeToEvent(ExceptionQueuedEvent.class, listener);

        try {
            input.updateModel(facesContext);
        } finally {
            facesContext.getApplication().unsubscribeFromEvent(ExceptionQueuedEvent.class, listener);
        }

        assertFalse(input.isValid());
        assertEquals(1, queued.size());
        assertEquals("Amount: An error occurred when processing your submitted information.", queued.get(0).getSummary().trim());
        assertFalse(queued.get(0).getDetail().contains("secret"));
    }

    @Test
    public void testConversionMessageWithoutConverterMessageShowsLabel() {
        UIViewRoot root = facesContext.getApplication().getViewHandler().createView(facesContext, null);
        UIInput input = new UIInput();
        input.setRendererType(null);
        root.getChildren().add(input);
        input.getAttributes().put("label", "Amount");
        input.setConverter(new Converter<Object>() {
            @Override
            public Object getAsObject(FacesContext context, UIComponent component, String value) {
                throw new ConverterException(new IllegalArgumentException(value));
            }

            @Override
            public String getAsString(FacesContext context, UIComponent component, Object value) {
                return String.valueOf(value);
            }
        });
        input.setSubmittedValue("x");

        input.validate(facesContext);

        checkMessages(1);
        assertEquals("Amount: Conversion error occurred.", facesContext.getMessages().next().getSummary());
    }

    // --------------------------------------------------------- Support Methods
    // Check that the number of queued messages equals the expected count
    // and that each of them is of severity ERROR
    protected void checkMessages(int expected) {
        facesContext.getExceptionHandler().handle();
        int n = 0;
        Iterator<FacesMessage> messages = facesContext.getMessages();
        while (messages.hasNext()) {
            FacesMessage message = messages.next();
            assertEquals(FacesMessage.SEVERITY_ERROR, message.getSeverity());
            n++;
            // System.err.println(message.getSummary());
        }
        assertEquals(expected, n);
    }

    // Create a pristine component of the type to be used in state holder tests
    @Override
    protected UIComponent createComponent() {
        UIComponent component = new UIInput();
        component.setRendererType(null);
        return component;
    }

    protected boolean listenersAreEqual(FacesContext context, UIInput comp1, UIInput comp2) {

        ValueChangeListener list1[] = comp1.getValueChangeListeners();
        ValueChangeListener list2[] = comp2.getValueChangeListeners();
        assertNotNull(list1);
        assertNotNull(list2);
        assertEquals(list1.length, list2.length);
        for (int i = 0; i < list1.length; i++) {
            assertTrue(list1[i].getClass() == list2[i].getClass());
        }
        return true;
    }

    protected void setupNewValue(UIInput input) {
        input.setSubmittedValue("foo");
    }

    protected boolean validatorsAreEqual(FacesContext context, UIInput comp1, UIInput comp2) {

        Validator list1[] = comp1.getValidators();
        Validator list2[] = comp2.getValidators();
        assertNotNull(list1);
        assertNotNull(list2);
        assertEquals(list1.length, list2.length);
        for (int i = 0; i < list1.length; i++) {
            assertTrue(list1[i].getClass() == list2[i].getClass());
        }
        return true;
    }

    // The previous value only feeds the ValueChangeEvent, so validate() must not evaluate the value
    // expression to obtain it when no ValueChangeListener could receive that event.
    @Test
    public void testValidateSkipsPreviousValueWhenNobodyListens() {
        CountingValueExpression valueExpression = new CountingValueExpression();
        UIInput input = newInputWithValueExpression(valueExpression);

        input.validate(facesContext);

        // Guard against a vacuous assertion: the read only happens on the valid branch, so prove it ran.
        assertTrue(input.isValid());
        assertTrue(input.isLocalValueSet());
        assertEquals(0, valueExpression.reads, "value expression must not be evaluated");
    }

    @Test
    public void testValidateReadsPreviousValueWhenObserved() {
        CountingValueExpression valueExpression = new CountingValueExpression();
        UIInput input = newInputWithValueExpression(valueExpression);
        input.addValueChangeListener(new ValueChangeListenerTestImpl("VCL"));

        input.validate(facesContext);

        assertTrue(input.isValid());
        assertTrue(input.isLocalValueSet());
        assertEquals(1, valueExpression.reads, "value expression must be evaluated once");
    }

    // Submitting the value the expression already holds keeps compareValues() false, so no
    // ValueChangeEvent is queued and the component needs no parent to queue it onto.
    private static UIInput newInputWithValueExpression(CountingValueExpression valueExpression) {
        UIInput input = new UIInput();
        input.setRendererType(null);
        input.setValueExpression("value", valueExpression);
        input.setSubmittedValue(CountingValueExpression.VALUE);
        return input;
    }

    private static final class CountingValueExpression extends ValueExpression {

        private static final long serialVersionUID = 1L;

        static final String VALUE = "unchanged";

        int reads;

        @Override
        public Object getValue(ELContext context) {
            reads++;
            return VALUE;
        }

        @Override
        public void setValue(ELContext context, Object value) {
            // no-op
        }

        @Override
        public boolean isReadOnly(ELContext context) {
            return false;
        }

        @Override
        public Class<?> getType(ELContext context) {
            return String.class;
        }

        @Override
        public Class<?> getExpectedType() {
            return String.class;
        }

        @Override
        public String getExpressionString() {
            return "#{test.value}";
        }

        @Override
        public boolean isLiteralText() {
            return false;
        }

        @Override
        public boolean equals(Object other) {
            return this == other;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }
}
