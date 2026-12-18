/*
 * Copyright (c) 2021, 2026 Contributors to the Eclipse Foundation.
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

// MenuRenderer.java

package org.glassfish.mojarra.renderkit.html_basic;

import static java.lang.Integer.MIN_VALUE;
import static java.lang.reflect.Array.get;
import static java.lang.reflect.Array.getLength;
import static java.lang.reflect.Array.set;
import static java.lang.reflect.Modifier.isAbstract;
import static java.util.Arrays.stream;
import static java.util.logging.Level.FINE;
import static java.util.logging.Level.FINER;
import static java.util.logging.Level.SEVERE;
import static java.util.stream.Collectors.joining;
import static org.glassfish.mojarra.RIConstants.EMPTY_STRING;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.NO_VALUE;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.getSelectItems;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.renderPassThruAttributes;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.renderXHTMLStyleBooleanAttributes;
import static org.glassfish.mojarra.util.MessageUtils.CONVERSION_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.getExceptionMessage;
import static org.glassfish.mojarra.util.ReflectionUtils.lookupMethod;
import static org.glassfish.mojarra.util.RequestStateManager.TARGET_COMPONENT_ATTRIBUTE_NAME;
import static org.glassfish.mojarra.util.Util.getConverterForClass;
import static org.glassfish.mojarra.util.Util.isAllNull;

import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import jakarta.el.ELException;
import jakarta.el.ExpressionFactory;
import jakarta.el.ValueExpression;
import jakarta.faces.FacesException;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UISelectItemGroups;
import jakarta.faces.component.UISelectMany;
import jakarta.faces.component.UISelectOne;
import jakarta.faces.component.ValueHolder;
import jakarta.faces.component.html.HtmlEvents.HtmlElementEvent;
import jakarta.faces.component.html.HtmlSelectManyCheckbox;
import jakarta.faces.component.html.HtmlSelectManyListbox;
import jakarta.faces.component.html.HtmlSelectManyMenu;
import jakarta.faces.component.html.HtmlSelectOneListbox;
import jakarta.faces.component.html.HtmlSelectOneMenu;
import jakarta.faces.component.html.HtmlSelectOneRadio;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.ConverterException;
import jakarta.faces.event.BehaviorEvent.FacesComponentEvent;
import jakarta.faces.model.SelectItem;
import jakarta.faces.model.SelectItemGroup;

import org.glassfish.mojarra.io.FastStringWriter;
import org.glassfish.mojarra.renderkit.AttributeManager;
import org.glassfish.mojarra.renderkit.Attributes;
import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.glassfish.mojarra.renderkit.SelectItemsIterator;
import org.glassfish.mojarra.util.RequestStateManager;
import org.glassfish.mojarra.util.ScopedRunner;
import org.glassfish.mojarra.util.Util;

/**
 * <B>MenuRenderer</B> is a class that renders the current value of <code>UISelectOne</code> or <code>UISelectMany</code> component as a list of menu options.
 */
public class MenuRenderer extends HtmlBasicInputRenderer {

    private static final Attributes ATTRIBUTES = AttributeManager.getAttributes(AttributeManager.Key.SELECTMANYMENU);

    // ---------------------------------------------------------- Public Methods

    // Typed disabled/readonly read for the whole select family this renderer (and its Listbox/SelectManyCheckbox/Radio
    // subclasses) handles, avoiding the reflective attributes-map lookup on the decode path.
    @Override
    protected boolean isDisabledOrReadonly(UIComponent component) {
        if (component instanceof HtmlSelectOneMenu select) {
            return select.isDisabled() || select.isReadonly();
        }
        if (component instanceof HtmlSelectManyMenu select) {
            return select.isDisabled() || select.isReadonly();
        }
        if (component instanceof HtmlSelectOneListbox select) {
            return select.isDisabled() || select.isReadonly();
        }
        if (component instanceof HtmlSelectManyListbox select) {
            return select.isDisabled() || select.isReadonly();
        }
        if (component instanceof HtmlSelectManyCheckbox select) {
            return select.isDisabled() || select.isReadonly();
        }
        if (component instanceof HtmlSelectOneRadio select) {
            return select.isDisabled() || select.isReadonly();
        }
        return super.isDisabledOrReadonly(component);
    }

    public Object convertSelectManyValue(FacesContext context, UISelectMany uiSelectMany, String[] newValues) throws ConverterException {

        // If we have no local value, try to get the valueExpression.
        ValueExpression valueExpression = uiSelectMany.getValueExpression("value");

        Object convertedValue = newValues; // default case, set local value

        // If we have a ValueExpression
        if (valueExpression != null) {
            Class<?> modelType = valueExpression.getType(context.getELContext());

            // Does the valueExpression resolve properly to something with a type?
            if (modelType != null) {
                convertedValue = convertSelectManyValuesForModel(context, uiSelectMany, modelType, newValues);
            }

            // If it could not be converted, as a fall back try the type of
            // the valueExpression's current value covering some edge cases such
            // as where the current value came from a Map.
            if (convertedValue == null) {
                Object value = valueExpression.getValue(context.getELContext());
                if (value != null) {
                    convertedValue = convertSelectManyValuesForModel(context, uiSelectMany, value.getClass(), newValues);
                }
            }

            if (convertedValue == null) {
                Object[] params = { newValues == null ? "" : stream(newValues).collect(joining("")), valueExpression.getExpressionString() };
                throw new ConverterException(getExceptionMessage(CONVERSION_ERROR_MESSAGE_ID, params));
            }
        }
        else {
            // No ValueExpression, just use Object array.
            convertedValue = convertSelectManyValuesForArray(context, uiSelectMany, Object.class, newValues);
        }

        // At this point, result is ready to be set as the value
        if (logger.isLoggable(FINE)) {
            logger.fine("SelectMany Component  " + uiSelectMany.getId() + " convertedValues " + convertedValue);
        }

        return convertedValue;
    }

    public Object convertSelectOneValue(FacesContext context, UISelectOne uiSelectOne, String newValue) throws ConverterException {

        if (isNoValueOrNull(newValue, uiSelectOne)) {
            return null;
        }

        Object convertedValue = super.getConvertedValue(context, uiSelectOne, newValue);

        if (logger.isLoggable(FINE)) {
            logger.fine("SelectOne Component  " + uiSelectOne.getId() + " convertedValue " + convertedValue);
        }

        return convertedValue;
    }

    @Override
    public void decode(FacesContext context, UIComponent component) {

        rendererParamsNotNull(context, component);

        if (!shouldDecode(component)) {
            return;
        }

        String clientId = decodeBehaviors(context, component);

        if (clientId == null) {
            clientId = component.getClientId(context);
        }

        // Currently we assume the model type to be of type string or
        // convertible to string and localized by the application.
        if (component instanceof UISelectMany) {
            decodeUISelectMany(context, (UISelectMany) component, clientId);
        }
        else {
            decodeUISelectOne(context, component, clientId);
        }
    }

    @Override
    public void encodeBegin(FacesContext context, UIComponent component) throws IOException {
        rendererParamsNotNull(context, component);
    }

    @Override
    public void encodeEnd(FacesContext context, UIComponent component) throws IOException {
        rendererParamsNotNull(context, component);

        if (!shouldEncode(component)) {
            return;
        }

        renderSelect(context, component);
    }

    @Override
    public Object getConvertedValue(FacesContext context, UIComponent component, Object submittedValue) throws ConverterException {

        if (component instanceof UISelectMany) {

            // Need to set the 'TARGET_COMPONENT_ATTRIBUTE_NAME' request attr so the
            // coerce-value call in the faces-api UISelectMany.matchValue will work
            // (need a better way to determine the currently processing UIComponent ...)
            RequestStateManager.set(context, TARGET_COMPONENT_ATTRIBUTE_NAME, component);

            return convertSelectManyValue(context, (UISelectMany) component, (String[]) submittedValue);
        }
        else {
            return convertSelectOneValue(context, (UISelectOne) component, (String) submittedValue);
        }

    }

    // ------------------------------------------------------- Protected Methods

    /*
     * Converts the provided string array and places them into the correct provided model type.
     */
    @SuppressWarnings("unchecked")
    protected Object convertSelectManyValuesForModel(FacesContext context, UISelectMany uiSelectMany, Class<?> modelType, String[] newValues) {

        if (modelType.isArray()) {
            return convertSelectManyValuesForArray(context, uiSelectMany, modelType.getComponentType(), newValues);
        }

        if (Collection.class.isAssignableFrom(modelType)) {
            return convertSelectManyValuesForCollection(context, uiSelectMany, (Class<? extends Collection<Object>>) modelType, newValues);
        }

        if (Object.class.equals(modelType)) {
            if (uiSelectMany.getAttributes().get("collectionType") != null) {
                return convertSelectManyValuesForCollection(context, uiSelectMany, null, newValues);
            }
            else {
                return convertSelectManyValuesForArray(context, uiSelectMany, modelType, newValues);
            }
        }

        throw new FacesException("Target model Type is no a Collection or Array");
    }

    protected Object convertSelectManyValuesForArray(FacesContext context, UISelectMany uiSelectMany, Class<?> elementType, String[] newValues)
        throws ConverterException
    {

        Object array;
        Converter<?> converter;
        int length = newValues != null ? newValues.length : 0;

        // Optimization: If the elementType is String, we don't need conversion. Just
        // return newValues.
        if (elementType.equals(String.class)) {
            return newValues;
        }

        try {
            array = Array.newInstance(elementType, length);
        }
        catch (Exception e) {
            throw new ConverterException(e);
        }

        // Bail out now if we have no new values, returning our oh-so-useful zero-length
        // array.
        if (newValues == null) {
            return array;
        }

        // Obtain a converter.
        converter = uiSelectMany.getConverter();

        if (converter == null) {

            // Look for a by-type converter based on model value.
            converter = getConverterForClass(elementType, context);

            if (converter == null) {

                // If that also fails, and the attached values are of Object type, we
                // don't need conversion.
                if (elementType.equals(Object.class)) {
                    return newValues;
                }

                Object[] params = { stream(newValues).collect(joining(" ")), "null Converter" };
                throw new ConverterException(getExceptionMessage(CONVERSION_ERROR_MESSAGE_ID, params));
            }
        }

        for (int i = 0; i < length; i++) {
            Object converted = converter.getAsObject(context, uiSelectMany, newValues[i]);
            set(array, i, converted);

            if (!elementType.isPrimitive() && logger.isLoggable(FINE)) {
                logger.fine("String value: " + newValues[i] + " converts to : " + converted);
            }
        }

        return array;
    }

    protected Collection<Object> convertSelectManyValuesForCollection(
        FacesContext context, UISelectMany uiSelectMany,
        Class<? extends Collection<Object>> collectionType, String[] newValues
    )
    {

        Collection<Object> collection = null;
        Converter<?> converter;
        int length = null != newValues ? newValues.length : 0;

        // See if the collectionType hint is available, if so, use that.
        Object collectionTypeHint = uiSelectMany.getAttributes().get("collectionType");
        if (collectionTypeHint != null) {
            collection = createCollectionFromHint(collectionTypeHint);
        }
        else {
            // Try to get a new Collection to store the values based by trying to create a
            // clone.
            @SuppressWarnings("unchecked")
            Collection<Object> currentValue = (Collection<Object>) uiSelectMany.getValue();
            if (currentValue != null) {
                collection = cloneValue(currentValue);
            }

            // No cloned instance so if the modelType happens to represent a concrete type
            // (probably not the norm).
            // Try to reflect a no-argument constructor and invoke if available.
            if (collection == null) {
                collection = createCollection(currentValue, collectionType);
            }

            // No suitable instance to work with, make our best guess based on the type.
            if (collection == null) {
                collection = bestGuess(collectionType, length);
            }
        }

        // Bail out now if we have no new values, returning our oh-so-useful empty
        // collection.
        if (newValues == null) {
            return collection;
        }

        // Obtain a converter.
        converter = uiSelectMany.getConverter();

        if (converter != null) {
            // Convert the usual way.
            for (String newValue : newValues) {
                Object converted = converter.getAsObject(context, uiSelectMany, newValue);

                if (logger.isLoggable(FINE)) {
                    logger.fine("String value: " + newValue + " converts to : " + converted);
                }

                collection.add(converted);
            }
        }
        else {
            // First collect all available object items as string.
            SelectItemsIterator<SelectItem> iterator = new SelectItemsIterator<>(context, uiSelectMany);
            Map<String, Object> availableItems = new HashMap<>();

            while (iterator.hasNext()) {
                SelectItem item = iterator.next();

                if (item instanceof SelectItemGroup) {
                    for (SelectItem groupItem : ((SelectItemGroup) item).getSelectItems()) {
                        String asString = getFormattedValue(context, uiSelectMany, groupItem.getValue());
                        availableItems.put(asString, groupItem.getValue());
                    }
                }
                else {
                    String asString = getFormattedValue(context, uiSelectMany, item.getValue());
                    availableItems.put(asString, item.getValue());
                }
            }

            // Then "convert" submitted value to object based on collected available
            // object items.
            for (String newValue : newValues) {
                collection.add(availableItems.containsKey(newValue) ? availableItems.get(newValue) : newValue);
            }
        }

        return collection;
    }

    /**
     * Renders the <code>option</code> of the given item, with the pass-through attributes of the given select component, or with none when it is
     * <code>null</code>. Returns <code>false</code> when the item is hidden.
     */
    protected boolean renderOption(
        FacesContext context, UIComponent component, UIComponent selectComponent, Converter<?> converter, SelectItem curItem,
        Object currentSelections, Object[] submittedValues, OptionComponentInfo optionInfo
    ) throws IOException
    {

        Object valuesArray;
        Object itemValue;
        String valueString = getFormattedValue(context, component, curItem.getValue(), converter);
        boolean containsValue;
        if (submittedValues != null) {
            containsValue = containsaValue(submittedValues);
            if (containsValue) {
                valuesArray = submittedValues;
                itemValue = valueString;
            }
            else {
                valuesArray = currentSelections;
                itemValue = curItem.getValue();
            }
        }
        else {
            valuesArray = currentSelections;
            itemValue = curItem.getValue();
        }

        boolean isSelected = isSelected(context, component, itemValue, valuesArray, converter);
        if (optionInfo.isHideNoSelection() && curItem.isNoSelectionOption() && currentSelections != null && !isSelected) {
            return false;
        }

        ResponseWriter writer = context.getResponseWriter();
        assert writer != null;
        writer.writeText("\t", component, null);
        writer.startElement("option", selectComponent);
        writer.writeAttribute("value", valueString, "value");

        if (isSelected) {
            writer.writeAttribute("selected", true, "selected");
        }

        // if the component is disabled, "disabled" attribute would be rendered
        // on "select" tag, so don't render "disabled" on every option.
        if (!optionInfo.isDisabled() && curItem.isDisabled()) {
            writer.writeAttribute("disabled", true, "disabled");
        }

        String labelClass;
        if (optionInfo.isDisabled() || curItem.isDisabled()) {
            labelClass = optionInfo.getDisabledClass();
        }
        else {
            labelClass = optionInfo.getEnabledClass();
        }
        if (labelClass != null) {
            writer.writeAttribute("class", labelClass, "labelClass");
        }

        final String label = curItem.isEscape() ? Optional.ofNullable(curItem.getLabel()).orElse(valueString) : curItem.getLabel();

        if (curItem.isEscape()) {
            writer.writeText(label, component, "label");
        }
        else {
            writer.write(label);
        }

        writer.endElement("option");
        writer.writeText("\n", component, null);

        return true;
    }

    protected void writeDefaultSize(ResponseWriter writer, int itemCount) throws IOException {
        // if size is not specified default to 1.
        writer.writeAttribute("size", "1", "size");
    }

    protected boolean containsaValue(Object valueArray) {

        if (valueArray != null) {
            int len = getLength(valueArray);
            for (int i = 0; i < len; i++) {
                Object value = Array.get(valueArray, i);
                if (value != null && !value.equals(NO_VALUE)) {
                    return true;
                }
            }
        }

        return false;
    }

    @SuppressWarnings("unchecked")
    protected Object getCurrentSelectedValues(UIComponent component) {

        if (component instanceof UISelectMany) {
            UISelectMany select = (UISelectMany) component;
            Object value = select.getValue();
            if (value == null) {
                return null;
            }
            if (value instanceof Collection) {
                return ((Collection<Object>) value).toArray();
            }
            else if (value.getClass().isArray()) {
                if (getLength(value) == 0) {
                    return null;
                }
            }
            else if (!value.getClass().isArray()) {
                logger.warning("The UISelectMany value should be an array or a collection type, the actual type is " + value.getClass().getName());
            }

            return value;
        }

        UISelectOne select = (UISelectOne) component;
        Object val = select.getValue();
        if (val != null) {
            return new Object[] { val };
        }

        return null;
    }

    // To derive a selectOne type component from this, override
    // these methods.
    protected String getMultipleText(UIComponent component) {

        if (component instanceof UISelectMany) {
            return " multiple ";
        }

        return EMPTY_STRING;
    }

    protected Object[] getSubmittedSelectedValues(UIComponent component) {

        if (component instanceof UISelectMany) {
            UISelectMany select = (UISelectMany) component;
            return (Object[]) select.getSubmittedValue();
        }

        UISelectOne select = (UISelectOne) component;
        Object val = select.getSubmittedValue();
        if (val != null) {
            return new Object[] { val };
        }

        return null;
    }

    protected boolean isSelected(FacesContext context, UIComponent component, Object itemValue, Object valueArray, Converter<?> converter) {

        if (isAllNull(itemValue, valueArray)) {
            return true;
        }

        if (valueArray != null) {

            if (!valueArray.getClass().isArray()) {
                logger.warning("valueArray is not an array, the actual type is " + valueArray.getClass());
                return valueArray.equals(itemValue);
            }

            int len = getLength(valueArray);
            for (int i = 0; i < len; i++) {

                Object value = get(valueArray, i);

                if (isAllNull(itemValue, value)) {
                    return true;
                }

                if (value == null ^ itemValue == null) {
                    continue;
                }

                Object compareValue;
                if (converter == null) {
                    compareValue = coerceToModelType(context, itemValue, value.getClass());
                }
                else {
                    compareValue = itemValue;
                    if (compareValue instanceof String && !(value instanceof String)) {
                        // type mismatch between the time and the value we're
                        // comparing. Invoke the Converter.
                        compareValue = converter.getAsObject(context, component, (String) compareValue);
                    }
                }

                if (value.equals(compareValue)) {
                    return true;
                }

            }
        }

        return false;
    }

    protected int renderOptions(FacesContext context, UIComponent component, SelectItemsIterator<SelectItem> items) throws IOException {

        Converter<?> converter = component instanceof ValueHolder ? ((ValueHolder) component).getConverter() : null;
        int count = 0;
        Object currentSelections = getCurrentSelectedValues(component);
        Object[] submittedValues = getSubmittedSelectedValues(component);

        OptionComponentInfo optionInfo = new OptionComponentInfo(component);
        RequestStateManager.set(context, TARGET_COMPONENT_ATTRIBUTE_NAME, component);
        while (items.hasNext()) {
            SelectItem item = items.next();
            UIComponent selectComponent = items.currentSelectComponent();
            String var = RenderKitUtils.getPassThroughVar(selectComponent);

            if (var != null) {
                count += new ScopedRunner(context).with(var, items.currentElement())
                    .invokeThrowing(() -> renderItem(context, component, selectComponent, converter, item, currentSelections, submittedValues, optionInfo));
            }
            else {
                count += renderItem(context, component, selectComponent, converter, item, currentSelections, submittedValues, optionInfo);
            }
        }

        return count;
    }

    private int renderItem(
        FacesContext context, UIComponent component, UIComponent selectComponent, Converter<?> converter, SelectItem item,
        Object currentSelections, Object[] submittedValues, OptionComponentInfo optionInfo
    ) throws IOException
    {

        if (item instanceof SelectItemGroup) {
            return renderOptionGroup(context, component, selectComponent, converter, (SelectItemGroup) item, currentSelections, submittedValues, optionInfo);
        }

        return renderOption(context, component, selectComponent, converter, item, currentSelections, submittedValues, optionInfo) ? 1 : 0;
    }

    /**
     * Renders the <code>optgroup</code> of the given group, with the pass-through attributes of the given select component which produced it, and the
     * <code>option</code> of each of its items. See {@link #renderGroupItems(FacesContext, UIComponent, SelectItemGroup, GroupItemRenderer)}.
     */
    private int renderOptionGroup(
        FacesContext context, UIComponent component, UIComponent selectComponent, Converter<?> converter, SelectItemGroup group,
        Object currentSelections, Object[] submittedValues, OptionComponentInfo optionInfo
    ) throws IOException
    {

        ResponseWriter writer = context.getResponseWriter();
        writer.startElement("optgroup", selectComponent);
        writer.writeAttribute("label", group.getLabel(), "label");

        // if the component is disabled, "disabled" attribute would be rendered
        // on "select" tag, so don't render "disabled" on every option.
        if (!optionInfo.isDisabled() && group.isDisabled()) {
            writer.writeAttribute("disabled", true, "disabled");
        }

        int count = 1 + renderGroupItems(
            context, selectComponent, group, (item, itemComponent, index) -> renderOption(
                context, component, itemComponent,
                converter, item, currentSelections, submittedValues, optionInfo
            )
        );

        writer.endElement("optgroup");
        return count;
    }

    /**
     * Renders each item of the given group with the given renderer, and returns how many items it rendered. When a <code>UISelectItemGroups</code> produced the
     * group, each item is rendered with the nested <code>UISelectItem</code> or <code>UISelectItems</code> which produced it, with the <code>var</code> of that
     * child bound to its current element, and the <code>var</code> of the group bound to the member which produced the group. The value of each such child must
     * then be one which can be iterated again, as the renderer requires for any <code>UISelectItems</code>. Otherwise each item is rendered with
     * <code>null</code>, so that the pass-through attributes of the component which produced the group go on the outer-most element of the group only.
     */
    int renderGroupItems(FacesContext context, UIComponent selectComponent, SelectItemGroup group, GroupItemRenderer renderer) throws IOException {
        if (!hasChildWithPassThroughAttributes(selectComponent)) {
            return renderItemsOfGroup(context, group, null, renderer);
        }

        SelectItemsIterator<SelectItem> itemComponents = new SelectItemsIterator<>(context, selectComponent);
        String var = (String) selectComponent.getAttributes().get("var");

        if (var == null) {
            return renderItemsOfGroup(context, group, itemComponents, renderer);
        }

        return new ScopedRunner(context).with(var, group.getValue()).invokeThrowing(() -> renderItemsOfGroup(context, group, itemComponents, renderer));
    }

    private static int renderItemsOfGroup(
        FacesContext context, SelectItemGroup group, SelectItemsIterator<SelectItem> itemComponents,
        GroupItemRenderer renderer
    ) throws IOException
    {

        SelectItem[] items = group.getSelectItems();
        int count = 0;

        for (int index = 0; index < items.length; index++) {
            if (renderGroupItem(context, items[index], index, itemComponents, renderer)) {
                count++;
            }
        }

        return count;
    }

    private static boolean hasChildWithPassThroughAttributes(UIComponent selectComponent) {
        if (!(selectComponent instanceof UISelectItemGroups)) {
            return false;
        }

        for (UIComponent child : selectComponent.getChildren()) {
            Map<String, Object> attributes = child.getPassThroughAttributes(false);

            if (attributes != null && !attributes.isEmpty()) {
                return true;
            }
        }

        return false;
    }

    private static boolean renderGroupItem(
        FacesContext context, SelectItem item, int index, SelectItemsIterator<SelectItem> itemComponents,
        GroupItemRenderer renderer
    ) throws IOException
    {

        if (itemComponents == null || !itemComponents.hasNext()) {
            return renderer.render(item, null, index);
        }

        itemComponents.next();
        UIComponent itemComponent = itemComponents.currentSelectComponent();
        String var = RenderKitUtils.getPassThroughVar(itemComponent);

        if (var == null) {
            return renderer.render(item, itemComponent, index);
        }

        return new ScopedRunner(context).with(var, itemComponents.currentElement()).invokeThrowing(() -> renderer.render(item, itemComponent, index));
    }

    /**
     * Renders an item of a group.
     */
    @FunctionalInterface
    interface GroupItemRenderer {

        /**
         * Renders the given item, at the given index in its group, with the pass-through attributes of the given item component, or with none when it is
         * <code>null</code>. Returns <code>false</code> when the item is hidden.
         *
         * @param item the item to render.
         * @param itemComponent the component to start the element of the item with, or <code>null</code>.
         * @param index the index of the item in its group.
         * @return <code>false</code> when the item is hidden.
         * @throws IOException when an I/O error occurs.
         */
        boolean render(SelectItem item, UIComponent itemComponent, int index) throws IOException;

    }

    // Render the "select" portion..
    //
    protected void renderSelect(FacesContext context, UIComponent component) throws IOException {

        ResponseWriter writer = context.getResponseWriter();

        if (logger.isLoggable(FINER)) {
            logger.log(FINER, "Rendering 'select'");
        }

        writer.startElement("select", component);
        writeIdAttributeIfNecessary(context, writer, component);
        writer.writeAttribute("name", component.getClientId(context), "clientId");

        writeStyleClassAttributeIfNecessary(writer, component);

        if (!getMultipleText(component).equals("")) {
            writer.writeAttribute("multiple", true, "multiple");
        }

        // Determine how many option(s) we need to render, and update
        // the component's "size" attribute accordingly; The "size"
        // attribute will be rendered as one of the "pass thru" attributes
        SelectItemsIterator<SelectItem> items = getSelectItems(context, component);

        // Render the options to a buffer now so that we can determine
        // the size
        FastStringWriter bufferedWriter = new FastStringWriter(128);
        context.setResponseWriter(writer.cloneWithWriter(bufferedWriter));
        int count = renderOptions(context, component, items);
        context.setResponseWriter(writer);

        // If "size" is *not* set explicitly, we have to default it correctly
        Integer size = getSizeAttribute(component);
        if (size == null || size == MIN_VALUE) {
            size = count;
        }

        writeDefaultSize(writer, size);

        renderPassThruAttributes(context, writer, component, null, false, ATTRIBUTES, HtmlElementEvent.change, FacesComponentEvent.valueChange);
        renderXHTMLStyleBooleanAttributes(writer, component);

        // Now, write the buffered option content
        writer.write(bufferedWriter.toString());

        writer.endElement("select");

        RenderKitUtils.flushPendingBehaviorEventListeners(context, component, null);
    }

    protected Integer getSizeAttribute(UIComponent component) {
        if (component instanceof HtmlSelectOneListbox) {
            return ((HtmlSelectOneListbox) component).getSize();
        }
        else if (component instanceof HtmlSelectManyListbox) {
            return ((HtmlSelectManyListbox) component).getSize();
        }
        else {
            return null;
        }
    }

    protected Object coerceToModelType(FacesContext ctx, Object value, Class<?> itemValueType) {

        Object newValue;
        try {
            ExpressionFactory ef = ctx.getApplication().getExpressionFactory();
            newValue = ef.coerceToType(value, itemValueType);
        }
        catch (ELException | IllegalArgumentException ele) {
            // If coerceToType fails, per the docs it should throw
            // an ELException, however, GF 9.0 and 9.0u1 will throw
            // an IllegalArgumentException instead (see GF issue 1527).
            newValue = value;
        }

        return newValue;

    }

    /**
     * @param collection a Collection instance
     *
     * @return a new <code>Collection</code> instance or null if the instance cannot be created
     */
    @SuppressWarnings("unchecked")
    protected Collection<Object> createCollection(Collection<Object> collection, Class<? extends Collection<Object>> fallBackType) {

        Class<?> lookupClass = fallBackType;
        if (collection != null) {
            lookupClass = collection.getClass();
            if (lookupClass.getName().equals(Arrays.class.getName() + "$ArrayList")) {
                lookupClass = ArrayList.class;
            }
        }

        if (!lookupClass.isInterface() && !isAbstract(lookupClass.getModifiers())) {
            try {
                return (Collection<Object>) lookupClass.getDeclaredConstructor().newInstance();
            }
            catch (IllegalArgumentException | ReflectiveOperationException | SecurityException e) {
                if (logger.isLoggable(SEVERE)) {
                    logger.log(SEVERE, "Unable to create new Collection instance for type " + lookupClass.getName(), e);
                }
            }
        }

        return null;
    }

    /**
     * <p>
     * Utility method to invoke the the <code>clone</code> method on the provided value.
     * </p>
     *
     * @param value the value to clone
     * @return the result of invoking <code>clone()</code> or <code>null</code> if the value could not be cloned or does not implement the {@link Cloneable}
     * interface
     */
    protected Collection<Object> cloneValue(Object value) {

        if (value instanceof Cloneable) {

            // Even though Cloneable marks an instance of a Class as being
            // safe to call .clone(), .clone() by default is protected.
            // The Collection classes that do implement Cloneable do so at variable
            // locations within the class hierarchy, so we're stuck having to
            // use reflection.
            Method cloneMethod = lookupMethod(value, "clone");
            if (cloneMethod != null) {
                try {
                    @SuppressWarnings("unchecked")
                    Collection<Object> clonedCollected = (Collection<Object>) cloneMethod.invoke(value);
                    clonedCollected.clear();

                    return clonedCollected;
                }
                catch (IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
                    if (logger.isLoggable(SEVERE)) {
                        logger.log(SEVERE, "Unable to clone collection type: {0}", value.getClass().getName());
                        logger.log(SEVERE, e.toString(), e);
                    }
                }
            }
            else {
                // No public clone method
                if (logger.isLoggable(FINE)) {
                    logger.log(FINE, "Type {0} implements Cloneable, but has no public clone method.", value.getClass().getName());
                }
            }
        }

        return null;
    }

    /**
     * @param type the target model type
     * @param initialSize the initial size of the <code>Collection</code>
     * @return a <code>Collection</code> instance that best matches <code>type</code>
     */
    protected Collection<Object> bestGuess(Class<? extends Collection<Object>> type, int initialSize) {

        if (SortedSet.class.isAssignableFrom(type)) {
            return new TreeSet<>();
        }

        if (Queue.class.isAssignableFrom(type)) {
            return new LinkedList<>();
        }

        if (Set.class.isAssignableFrom(type)) {
            return new HashSet<>(initialSize);
        }

        // This covers the where type is List or Collection
        return new ArrayList<>(initialSize);
    }

    /**
     * <p>
     * Create a collection from the provided hint.
     *
     * @param collectionTypeHint the Collection type as either a String or Class
     * @return a new Collection instance
     */
    @SuppressWarnings("unchecked")
    protected Collection<Object> createCollectionFromHint(Object collectionTypeHint) {

        Class<? extends Collection<Object>> collectionType;
        if (collectionTypeHint instanceof Class) {
            collectionType = (Class<? extends Collection<Object>>) collectionTypeHint;
        }
        else if (collectionTypeHint instanceof String) {
            try {
                collectionType = Util.loadClass((String) collectionTypeHint, this);
            }
            catch (ClassNotFoundException cnfe) {
                throw new FacesException(cnfe);
            }
        }
        else {
            throw new FacesException("'collectionType' should resolve to type String or Class.  Found: " + collectionTypeHint.getClass().getName());
        }

        Collection<Object> createdCollection = createCollection(null, collectionType);
        if (createdCollection == null) {
            throw new FacesException("Unable to create collection type " + collectionType);
        }

        return createdCollection;
    }

    protected static boolean isHideNoSelection(UIComponent component) {
        Object result = component.getAttributes().get("hideNoSelectionOption");
        return result != null ? (Boolean) result : false;

    }

    // ------------------------------------------------------- Private Methods

    private void decodeUISelectMany(FacesContext context, UISelectMany component, String clientId) {

        Map<String, String[]> requestParameterValuesMap = context.getExternalContext().getRequestParameterValuesMap();

        if (requestParameterValuesMap.containsKey(clientId)) {
            String[] newValues = requestParameterValuesMap.get(clientId);

            if (newValues != null && newValues.length > 0) {
                DisabledSelectItemValues disabledSelectItemValues = new DisabledSelectItemValues(context, component);
                if (!disabledSelectItemValues.isEmpty()) {
                    List<String> newValuesList = new ArrayList<>(Arrays.asList(newValues));

                    if (newValuesList.removeIf(disabledSelectItemValues::isSelectedBy)) {
                        newValues = newValuesList.toArray(new String[newValuesList.size()]);
                    }
                }
            }

            setSubmittedValue(component, newValues);

            if (logger.isLoggable(FINE)) {
                logger.fine("submitted values for UISelectMany component " + component.getId() + " after decoding " + Arrays.toString(newValues));
            }
        }
        else {
            // Use the empty array, not null, to distinguish between an deselected UISelectMany and a disabled one
            setSubmittedValue(component, new String[0]);

            if (logger.isLoggable(FINE)) {
                logger.fine("Set empty array for UISelectMany component " + component.getId() + " after decoding ");
            }
        }
    }

    private void decodeUISelectOne(FacesContext context, UIComponent component, String clientId) {
        Map<String, String> requestParameterMap = context.getExternalContext().getRequestParameterMap();

        if (requestParameterMap.containsKey(clientId)) {
            String newValue = requestParameterMap.get(clientId);

            if (newValue != null && !newValue.isEmpty()) {
                if (isDisabledSelectItemValue(context, component, newValue)) {
                    newValue = NO_VALUE;
                }
            }

            setSubmittedValue(component, newValue);

            if (logger.isLoggable(FINE)) {
                logger.fine("submitted value for UISelectOne component " + component.getId() + " after decoding " + newValue);
            }

        }
        else {
            // there is no value, but this is different from a null value.
            setSubmittedValue(component, NO_VALUE);
        }
    }

    /**
     * Returns whether the given submitted value selects a disabled item of the given component: an item which is disabled itself, or which is in a disabled
     * group. The submitted value selects an item when it equals the item value as formatted for rendering, or when it converts to the item value.
     *
     * @param context the {@link FacesContext} for the current request
     * @param component the select component
     * @param submittedValue the submitted value
     * @return whether the given submitted value selects a disabled item
     */
    protected boolean isDisabledSelectItemValue(FacesContext context, UIComponent component, String submittedValue) {
        return new DisabledSelectItemValues(context, component).isSelectedBy(submittedValue);
    }

    /**
     * The values of the disabled items of a select component, collected once per decode, both as formatted for rendering and as they are, together with the
     * converters which turn a submitted value into an item value.
     */
    private final class DisabledSelectItemValues {

        private final FacesContext context;
        private final UIComponent component;
        private final List<Object> values = new ArrayList<>(2);
        private final Set<String> formattedValues = new HashSet<>(2);
        private final Collection<Converter<?>> converters;

        DisabledSelectItemValues(FacesContext context, UIComponent component) {
            this.context = context;
            this.component = component;
            collectDisabledSelectItemValues(RenderKitUtils.getSelectItems(context, component), false, values);
            Converter<?> componentConverter = ((ValueHolder) component).getConverter();
            Map<Class<?>, Converter<?>> convertersByType = new HashMap<>(2);

            for (Object value : values) {
                formattedValues.add(getFormattedValue(context, component, value, componentConverter));

                if (componentConverter == null && value != null && !(value instanceof String)) {
                    convertersByType.computeIfAbsent(value.getClass(), type -> getConverterForClass(type, context));
                }
            }

            converters = componentConverter != null && !values.isEmpty() ? List.of(componentConverter) : convertersByType.values();
        }

        boolean isEmpty() {
            return values.isEmpty();
        }

        boolean isSelectedBy(String submittedValue) {
            if (formattedValues.contains(submittedValue)) {
                return true;
            }

            for (Converter<?> converter : converters) {
                try {
                    if (values.contains(converter.getAsObject(context, component, submittedValue))) {
                        return true;
                    }
                }
                catch (ConverterException e) {
                    continue;
                }
            }

            return false;
        }

    }

    private static void collectDisabledSelectItemValues(
        Iterator<SelectItem> selectItems, boolean groupDisabled,
        List<Object> disabledSelectItemValues
    )
    {
        while (selectItems.hasNext()) {
            SelectItem selectItem = selectItems.next();
            boolean disabled = groupDisabled || selectItem.isDisabled();

            if (selectItem instanceof SelectItemGroup) {
                SelectItem[] groupItems = ((SelectItemGroup) selectItem).getSelectItems();

                if (groupItems != null) {
                    collectDisabledSelectItemValues(Arrays.asList(groupItems).iterator(), disabled, disabledSelectItemValues);
                }
            }
            else if (disabled) {
                disabledSelectItemValues.add(selectItem.getValue());
            }
        }
    }

    private boolean isNoValueOrNull(String newValue, UIComponent component) {
        if (NO_VALUE.equals(newValue)) {
            return true;
        }

        if (newValue == null) {
            if (logger.isLoggable(FINE)) {
                logger.fine("No conversion necessary for SelectOne Component  " + component.getId() + " since the new value is null ");
            }

            return true;
        }

        return false;
    }

}
