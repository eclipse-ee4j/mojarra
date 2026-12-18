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

// HtmlBasicRenderer.java

package org.glassfish.mojarra.renderkit.html_basic;

import static java.util.logging.Level.FINE;
import static java.util.logging.Level.WARNING;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.BEHAVIOR_EVENT_PARAM;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.BEHAVIOR_SOURCE_PARAM;
import static org.glassfish.mojarra.util.MessageUtils.CANT_WRITE_ID_ATTRIBUTE_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.getExceptionMessageString;
import static org.glassfish.mojarra.util.Util.componentIsDisabledOrReadonly;
import static org.glassfish.mojarra.util.Util.isEmpty;
import static org.glassfish.mojarra.util.Util.notNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.faces.application.FacesMessage;
import jakarta.faces.component.NamingContainer;
import jakarta.faces.component.UICommand;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UIParameter;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.ValueHolder;
import jakarta.faces.component.behavior.ClientBehavior;
import jakarta.faces.component.behavior.ClientBehaviorContext;
import jakarta.faces.component.behavior.ClientBehaviorHolder;
import jakarta.faces.component.search.SearchExpressionContext;
import jakarta.faces.component.search.SearchExpressionHandler;
import jakarta.faces.component.search.SearchExpressionHint;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.PartialResponseWriter;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.context.ResponseWriterWrapper;
import jakarta.faces.convert.Converter;
import jakarta.faces.convert.ConverterException;
import jakarta.faces.render.Renderer;
import jakarta.faces.view.facelets.FacetHandler;

import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.glassfish.mojarra.util.FacesLogger;
import org.glassfish.mojarra.util.MessageUtils;
import org.glassfish.mojarra.util.Util;

/**
 * <B>HtmlBasicRenderer</B> is a base class for implementing renderers for HtmlBasicRenderKit.
 */
public abstract class HtmlBasicRenderer extends Renderer<UIComponent> {

    // Log instance for this class
    protected static final Logger logger = FacesLogger.RENDERKIT.getLogger();

    protected static final Param[] EMPTY_PARAMS = new Param[0];

    // ------------------------------------------------------------ Constructors

    public HtmlBasicRenderer() {
        super();
    }

    // ---------------------------------------------------------- Public Methods

    @Override
    public String convertClientId(FacesContext context, String clientId) {
        return clientId;
    }

    @Override
    public void decode(FacesContext context, UIComponent component) {
        rendererParamsNotNull(context, component);

        if (!shouldDecode(component)) {
            return;
        }

        String clientId = decodeBehaviors(context, component);

        if (!(component instanceof UIInput)) {
            // decode needs to be invoked only for components that are
            // instances or subclasses of UIInput.
            if (logger.isLoggable(Level.FINE)) {
                logger.log(Level.FINE, "No decoding necessary since the component {0} is not an instance or a sub class of UIInput", component.getId());
            }
            return;
        }

        if (clientId == null) {
            clientId = component.getClientId(context);
        }

        assert clientId != null;
        Map<String, String> requestMap = context.getExternalContext().getRequestParameterMap();
        // Don't overwrite the value unless you have to!
        String newValue = requestMap.get(clientId);
        if (newValue != null) {
            setSubmittedValue(component, newValue);
            if (logger.isLoggable(Level.FINE)) {
                logger.log(Level.FINE, "new value after decoding {0}", newValue);
            }
        }

    }

    @Override
    public void encodeEnd(FacesContext context, UIComponent component) throws IOException {
        rendererParamsNotNull(context, component);

        if (!shouldEncode(component)) {
            return;
        }

        ResponseWriter writer = context.getResponseWriter();
        assert writer != null;

        String currentValue = getCurrentValue(context, component);
        if (logger.isLoggable(Level.FINE)) {
            logger.log(Level.FINE, "Value to be rendered {0}", currentValue);
        }
        getEndTextToRender(context, component, currentValue);

    }

    @Override
    public boolean getRendersChildren() {
        return true;
    }

    // ------------------------------------------------------- Protected Methods

    // Decodes Behaviors if any match the behavior source/event.
    // As a convenience, returns component id, but only if it
    // was retrieved. This allows us to avoid duplicating
    // calls to getClientId(), which can be expensive for
    // deep component trees.
    protected final String decodeBehaviors(FacesContext context, UIComponent component) {

        if (!(component instanceof ClientBehaviorHolder)) {
            return null;
        }

        ClientBehaviorHolder holder = (ClientBehaviorHolder) component;
        Map<String, List<ClientBehavior>> behaviors = holder.getClientBehaviors();
        if (behaviors.isEmpty()) {
            return null;
        }

        String behaviorEvent = BEHAVIOR_EVENT_PARAM.getValue(context);

        if (null != behaviorEvent) {
            List<ClientBehavior> behaviorsForEvent = behaviors.get(behaviorEvent);

            if (behaviorsForEvent != null && behaviorsForEvent.size() > 0) {
                String behaviorSource = BEHAVIOR_SOURCE_PARAM.getValue(context);
                String clientId = component.getClientId();
                if (isBehaviorSource(context, behaviorSource, clientId)) {
                    for (ClientBehavior behavior : behaviorsForEvent) {
                        behavior.decode(context, component);
                    }
                }

                return clientId;
            }
        }

        return null;
    }

    /**
     * @param ctx the <code>FacesContext</code> for the current request
     * @param behaviorSourceId the ID of the behavior source
     * @param componentClientId the client ID of the component being decoded
     * @return <code>true</code> if the behavior source is for the component being decoded, otherwise <code>false</code>
     */
    protected boolean isBehaviorSource(FacesContext ctx, String behaviorSourceId, String componentClientId) {

        return behaviorSourceId != null && behaviorSourceId.equals(componentClientId);

    }

    /**
     * <p>
     * Conditionally augment an id-reference value.
     * </p>
     * <p>
     * If the <code>forValue</code> doesn't already include a generated suffix, but the id of the <code>fromComponent</code> does include a generated suffix,
     * then append the suffix from the <code>fromComponent</code> to the <code>forValue</code>. Otherwise just return the <code>forValue</code> as is.
     * </p>
     *
     * @param forValue - the basic id-reference value.
     * @param fromComponent - the component that holds the <code>forValue</code>.
     *
     * @return the (possibly augmented) <code>forValue</code>.
     */
    protected String augmentIdReference(String forValue, UIComponent fromComponent) {
        int forSuffix = forValue.lastIndexOf(UIViewRoot.UNIQUE_ID_PREFIX);
        if (forSuffix <= 0) {
            // if the for-value doesn't already have a suffix present
            String id = fromComponent.getId();
            if (id != null) {
                int idSuffix = id.lastIndexOf(UIViewRoot.UNIQUE_ID_PREFIX);
                if (idSuffix > 0) {
                    // but the component's own id does have a suffix
                    if (logger.isLoggable(Level.FINE)) {
                        logger.fine("Augmenting for attribute with " + id.substring(idSuffix) + " suffix from Id attribute");
                    }
                    forValue += id.substring(idSuffix);
                }
            }
        }

        return forValue;
    }

    /**
     * <p>
     * Render nested child components by invoking the encode methods on those components, but only when the <code>rendered</code> property is <code>true</code>.
     * </p>
     *
     * @param context FacesContext for the current request
     * @param component the component to recursively encode
     *
     * @throws IOException if an error occurrs during the encode process
     */
    protected void encodeRecursive(FacesContext context, UIComponent component) throws IOException {
        encodeRecursive(context, component, false);
    }

    /**
     * <p>
     * Render nested child components by invoking the encode methods on those components, but only when the <code>rendered</code> property is <code>true</code>.
     * </p>
     *
     * @param context FacesContext for the current request
     * @param component the component to recursively encode
     * @param facet whether the component is a facet; in such case the pass-through attributes of its <code>f:facet</code> tag are written to the element
     * currently started by the parent renderer
     *
     * @throws IOException if an error occurrs during the encode process
     */
    protected void encodeRecursive(FacesContext context, UIComponent component, boolean facet) throws IOException {

        // suppress rendering if "rendered" property on the component is
        // false.
        if (!component.isRendered()) {
            return;
        }

        Map<String, Object> facetPassThroughAttributes = facet ? FacetHandler.getPassThroughAttributes(component) : Collections.emptyMap();

        if (!facetPassThroughAttributes.isEmpty()) {
            HtmlResponseWriter html = getHtmlResponseWriter(context.getResponseWriter());

            if (html != null) {
                html.writePassthroughAttributes(facetPassThroughAttributes);
            }
        }

        // Render this component and its children recursively
        component.encodeBegin(context);
        if (component.getRendersChildren()) {
            component.encodeChildren(context);
        }
        else {
            Iterator<UIComponent> kids = getChildren(component);
            while (kids.hasNext()) {
                UIComponent kid = kids.next();
                encodeRecursive(context, kid);
            }
        }
        component.encodeEnd(context);

    }

    /**
     * Returns the {@link HtmlResponseWriter} at the end of the given chain of {@link ResponseWriterWrapper}s, such as the {@link PartialResponseWriter} of an
     * ajax render, or <code>null</code> when the chain ends in another writer.
     */
    private static HtmlResponseWriter getHtmlResponseWriter(ResponseWriter writer) {
        ResponseWriter current = writer;

        while (current instanceof ResponseWriterWrapper wrapper) {
            current = wrapper.getWrapped();
        }

        return current instanceof HtmlResponseWriter html ? html : null;
    }

    /**
     * @param component <code>UIComponent</code> for which to extract children
     *
     * @return an Iterator over the children of the specified component, selecting only those that have a <code>rendered</code> property of <code>true</code>.
     */
    protected Iterator<UIComponent> getChildren(UIComponent component) {

        int childCount = component.getChildCount();
        if (childCount > 0) {
            return component.getChildren().iterator();
        }
        else {
            return Collections.<UIComponent>emptyList().iterator();
        }

    }

    /**
     * @param context the FacesContext for the current request
     * @param component the UIComponent whose value we're interested in
     *
     * @return the value to be rendered and formats it if required. Sets to empty string if value is null.
     */
    protected String getCurrentValue(FacesContext context, UIComponent component) {

        if (component instanceof UIInput) {
            Object submittedValue = ((UIInput) component).getSubmittedValue();
            if (submittedValue != null) {
                // value may not be a String...
                return submittedValue.toString();
            }
        }

        String currentValue = null;
        Object currentObj = getValue(component);
        currentValue = getFormattedValue(context, component, currentObj);
        return currentValue;

    }

    /**
     * Renderers override this method to write appropriate HTML content into the buffer.
     *
     * @param context the FacesContext for the current request
     * @param component the UIComponent of interest
     * @param currentValue <code>component</code>'s current value
     *
     * @throws IOException if an error occurs rendering the text
     */
    protected void getEndTextToRender(FacesContext context, UIComponent component, String currentValue) throws IOException {

        // no-op unless overridden

    }

    /**
     * @param component Component from which to return a facet
     * @param name Name of the desired facet
     *
     * @return the specified facet from the specified component, but <strong>only</strong> if its <code>rendered</code> property is set to <code>true</code>.
     */
    protected UIComponent getFacet(UIComponent component, String name) {

        UIComponent facet = null;
        if (component.getFacetCount() > 0) {
            facet = component.getFacet(name);
            if (facet != null && !facet.isRendered()) {
                facet = null;
            }
        }
        return facet;

    }

    /**
     * Locates the component identified by <code>forComponent</code>
     *
     * @param context the FacesContext for the current request
     * @param forComponent - the component to search for
     * @param component - the starting point in which to begin the search
     *
     * @return the component with the the <code>id</code> that matches <code>forComponent</code> otherwise null if no match is found.
     */
    protected UIComponent getForComponent(FacesContext context, String forComponent, UIComponent component) {
        if (forComponent == null || forComponent.isEmpty()) {
            return null;
        }

        UIComponent result = null;
        UIComponent currentParent = component;
        try {
            // Check the naming container of the current
            // component for component identified by
            // 'forComponent'
            while (currentParent != null) {
                // If the current component is a NamingContainer,
                // see if it contains what we're looking for.
                result = currentParent.findComponent(forComponent);
                if (result != null) {
                    break;
                }
                // if not, start checking further up in the view
                currentParent = currentParent.getParent();
            }

            // no hit from above, scan for a NamingContainer
            // that contains the component we're looking for from the root.
            if (result == null) {
                result = findUIComponentBelow(context.getViewRoot(), forComponent);
            }
        }
        catch (Exception e) {
            if (logger.isLoggable(Level.FINEST)) {
                logger.log(Level.FINEST, "Unable to find for component", e);
            }
        }
        // log a message if we were unable to find the specified
        // component (probably a misconfigured 'for' attribute
        if (result == null) {
            if (logger.isLoggable(Level.WARNING)) {
                logger.warning(MessageUtils.getExceptionMessageString(MessageUtils.COMPONENT_NOT_FOUND_IN_VIEW_WARNING_ID, forComponent));
            }
        }
        return result;

    }

    /**
     * Overloads getFormattedValue to take a advantage of a previously obtained converter.
     *
     * @param context the FacesContext for the current request
     * @param component UIComponent of interest
     * @param currentValue the current value of <code>component</code>
     * @param converter the component's converter
     * @return the currentValue after any associated Converter has been applied
     *
     * @throws ConverterException if the value cannot be converted
     */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    protected String getFormattedValue(FacesContext context, UIComponent component, Object currentValue, Converter converter) throws ConverterException {

        // formatting is supported only for components that support
        // converting value attributes.
        if (!(component instanceof ValueHolder)) {
            if (currentValue != null) {
                return currentValue.toString();
            }
            return null;
        }

        if (converter == null) {
            // If there is a converter attribute, use it to to ask application
            // instance for a converter with this identifier.
            converter = ((ValueHolder) component).getConverter();
        }

        if (converter == null) {
            // if value is null and no converter attribute is specified, then
            // return a zero length String.
            if (currentValue == null) {
                return "";
            }
            // Do not look for "by-type" converters for Strings
            if (currentValue instanceof String) {
                return (String) currentValue;
            }

            // if converter attribute set, try to acquire a converter
            // using its class type.

            Class<?> converterType = currentValue.getClass();
            converter = Util.getConverterForClass(converterType, context);

            // if there is no default converter available for this identifier,
            // assume the model type to be String.
            if (converter == null) {
                return currentValue.toString();
            }
        }

        return converter.getAsString(context, component, currentValue);
    }

    /**
     * @param context the FacesContext for the current request
     * @param component UIComponent of interest
     * @param currentValue the current value of <code>component</code>
     *
     * @return the currentValue after any associated Converter has been applied
     *
     * @throws ConverterException if the value cannot be converted
     */
    protected String getFormattedValue(FacesContext context, UIComponent component, Object currentValue) throws ConverterException {

        return getFormattedValue(context, component, currentValue, null);

    }

    private static final Set<SearchExpressionHint> EXPRESSION_HINTS = EnumSet.of(
        SearchExpressionHint.IGNORE_NO_RESULT,
        SearchExpressionHint.RESOLVE_SINGLE_COMPONENT
    );

    protected Iterator<FacesMessage> getMessageIter(FacesContext context, String forComponent, UIComponent component) {
        // no "for" expression - return all messages
        if (forComponent == null) {
            return context.getMessages();
        }

        // zero length "for" expression - global errors not associated with any component
        // returned
        if (forComponent.trim().isEmpty()) {
            return context.getMessages(null);
        }

        SearchExpressionHandler searchExpressionHandler = context.getApplication().getSearchExpressionHandler();
        String clientId = searchExpressionHandler
            .resolveClientId(SearchExpressionContext.createSearchExpressionContext(context, component, EXPRESSION_HINTS, null), forComponent);

        if (clientId == null) {
            return Collections.emptyIterator();
        }

        return context.getMessages(clientId);
    }

    /**
     * @param command the command which may have parameters
     *
     * @return an array of parameters
     */
    protected Param[] getParamList(UIComponent command) {

        if (command.getChildCount() > 0) {
            ArrayList<Param> parameterList = new ArrayList<>();

            for (UIComponent kid : command.getChildren()) {
                if (kid instanceof UIParameter) {
                    UIParameter uiParam = (UIParameter) kid;
                    if (!uiParam.isDisable()) {
                        Object value = uiParam.getValue();
                        Param param = new Param(uiParam.getName(), value == null ? null : value.toString());
                        parameterList.add(param);
                    }
                }
            }
            return parameterList.toArray(new Param[parameterList.size()]);
        }
        else {
            return EMPTY_PARAMS;
        }

    }

    /**
     * Collections parameters for use with Behavior script rendering. Similar to getParamList(), but returns a collection of ClientBehaviorContext.Parameter
     * instances.
     *
     * @param command the command which may have parameters
     *
     * @return a collection of ClientBehaviorContext.Parameter instances.
     */
    protected Collection<ClientBehaviorContext.Parameter> getBehaviorParameters(UIComponent command) {

        ArrayList<ClientBehaviorContext.Parameter> params = null;
        int childCount = command.getChildCount();

        if (childCount > 0) {

            for (UIComponent kid : command.getChildren()) {
                if (kid instanceof UIParameter) {
                    UIParameter uiParam = (UIParameter) kid;
                    String name = uiParam.getName();
                    Object value = uiParam.getValue();

                    if (!isEmpty(name)) {

                        if (params == null) {
                            params = new ArrayList<>(childCount);
                        }

                        params.add(new ClientBehaviorContext.Parameter(name, value));
                    }
                }
            }
        }

        return params == null ? Collections.<ClientBehaviorContext.Parameter>emptyList() : params;
    }

    protected Object getValue(UIComponent component) {
        // Make sure this method isn't being called except
        // from subclasses that override getValue()!
        throw new UnsupportedOperationException();
    }

    /**
     * Renderers override this method to store the previous value of the associated component.
     *
     * @param component the target component to which the submitted value will be set
     * @param value the value to set
     */
    protected void setSubmittedValue(UIComponent component, Object value) {
        // no-op unless overridden
    }

    /**
     * @param component the component of interest
     *
     * @return true if this renderer should render an id attribute.
     */
    protected boolean shouldWriteIdAttribute(UIComponent component) {

        // By default we only write the id attribute if:
        //
        // - We have a non-auto-generated id, or...
        // - We have client behaviors, or...
        // - The component is a UICommand, or...
        // - The component carries a behavior event attribute.
        //
        // The last two are attached via mojarra.ael(clientId, ...) which needs the id on the rendered element.
        // We assume that if client behaviors are present, they
        // may need access to the id (AjaxBehavior certainly does).

        String id = component.getId();

        if (id == null) {
            return RenderKitUtils.hasBehaviorEventAttribute(component);
        }

        return !id.startsWith(UIViewRoot.UNIQUE_ID_PREFIX)
            || component instanceof UICommand
            || hasClientBehaviors(component)
            || RenderKitUtils.hasBehaviorEventAttribute(component);
    }

    protected String writeIdAttributeIfNecessary(FacesContext context, ResponseWriter writer, UIComponent component) {

        String id = null;
        if (shouldWriteIdAttribute(component)) {
            try {
                writer.writeAttribute("id", id = component.getClientId(context), "id");
            }
            catch (IOException e) {
                if (logger.isLoggable(WARNING)) {
                    logger.warning(getExceptionMessageString(CANT_WRITE_ID_ATTRIBUTE_ERROR_MESSAGE_ID, e.getMessage()));
                }
            }
        }

        return id;
    }

    protected void writeStyleClassAttributeIfNecessary(ResponseWriter writer, UIComponent component) throws IOException {

        String styleClass = (String) RenderKitUtils.getAttributeIfSet(component, "styleClass");
        if (styleClass != null) {
            writer.writeAttribute("class", styleClass, "styleClass");
        }
    }

    protected void writeStyleAttributeIfNecessary(ResponseWriter writer, UIComponent component) throws IOException {

        String style = (String) RenderKitUtils.getAttributeIfSet(component, "style");
        if (style != null) {
            writer.writeAttribute("style", style, "style");
        }
    }

    protected void rendererParamsNotNull(FacesContext context, UIComponent component) {
        notNull("context", context);
        notNull("component", component);
    }

    protected boolean shouldEncode(UIComponent component) {

        // Suppress rendering if "rendered" property on the component is false.
        if (!component.isRendered()) {
            if (logger.isLoggable(FINE)) {
                logger.log(FINE, "End encoding component {0} since rendered attribute is set to false", component.getId());
            }
            return false;
        }

        return true;
    }

    protected boolean shouldDecode(UIComponent component) {

        if (isDisabledOrReadonly(component)) {
            if (logger.isLoggable(FINE)) {
                logger.log(FINE, "No decoding necessary since the component {0} is disabled or read-only", component.getId());
            }
            return false;
        }

        return true;
    }

    /**
     * Whether the component is disabled or read-only (and therefore should not decode). {@code disabled}/{@code
     * readonly} are properties of editable inputs ({@link UIInput}, which includes the selects) and commands ({@link UICommand}). Any other component (outputs,
     * panels) can still carry them as plain attributes, which matter only when the component has client behaviors to decode; without those, the reflective
     * attributes-map read is skipped. Renderers bound to a concrete input/command type override this to read the typed getters directly.
     */
    protected boolean isDisabledOrReadonly(UIComponent component) {
        if (component instanceof UIInput || component instanceof UICommand || hasClientBehaviors(component)) {
            return componentIsDisabledOrReadonly(component);
        }
        return false;
    }

    private static boolean hasClientBehaviors(UIComponent component) {
        return component instanceof ClientBehaviorHolder && !((ClientBehaviorHolder) component).getClientBehaviors().isEmpty();
    }

    protected boolean shouldEncodeChildren(UIComponent component) {

        // Suppress rendering if "rendered" property on the component is false.
        if (!component.isRendered()) {
            if (logger.isLoggable(FINE)) {
                logger.log(FINE, "Children of component {0} will not be encoded since this component's rendered attribute is false", component.getId());
            }
            return false;
        }

        return true;
    }

    // --------------------------------------------------------- Private Methods

    /**
     * <p>
     * Recursively searches for {@link NamingContainer}s from the given start point looking for the component with the <code>id</code> specified by
     * <code>forComponent</code>.
     *
     * @param startPoint - the starting point in which to begin the search
     * @param forComponent - the component to search for
     *
     * @return the component with the the <code>id</code that matches
     *         <code>forComponent</code> otheriwse null if no match is found.
     */
    private static UIComponent findUIComponentBelow(UIComponent startPoint, String forComponent) {

        UIComponent retComp = null;
        if (startPoint.getChildCount() > 0) {
            List<UIComponent> children = startPoint.getChildren();
            for (int i = 0, size = children.size(); i < size; i++) {
                UIComponent comp = children.get(i);

                if (comp instanceof NamingContainer) {
                    try {
                        retComp = comp.findComponent(forComponent);
                    }
                    catch (IllegalArgumentException iae) {
                        continue;
                    }
                }

                if (retComp == null) {
                    if (comp.getChildCount() > 0) {
                        retComp = findUIComponentBelow(comp, forComponent);
                    }
                }

                if (retComp != null) {
                    break;
                }
            }
        }
        return retComp;

    }

    // ----------------------------------------------------------- Inner Classes

    /**
     * <p>
     * Simple class to encapsulate the name and value of a <code>UIParameter</code>.
     */
    public static class Param {

        public String name;
        public String value;

        // -------------------------------------------------------- Constructors

        public Param(String name, String value) {

            this.name = name;
            this.value = value;

        }

    }

    /**
     * Structure to hold common info used by Select* components to reduce the number of times component attributes are evaluated when rendering options.
     */
    public static class OptionComponentInfo {

        final String disabledClass;
        final String enabledClass;
        final String selectedClass;
        final String unselectedClass;
        final boolean disabled;
        final boolean hideNoSelection;

        public OptionComponentInfo(UIComponent component) {
            Map<String, Object> attributes = component.getAttributes();
            disabledClass = (String) attributes.get("disabledClass");
            enabledClass = (String) attributes.get("enabledClass");
            selectedClass = (String) attributes.get("selectedClass");
            unselectedClass = (String) attributes.get("unselectedClass");
            disabled = Util.componentIsDisabled(component);
            hideNoSelection = MenuRenderer.isHideNoSelection(component);
        }

        public String getDisabledClass() {
            return disabledClass;
        }

        public String getEnabledClass() {
            return enabledClass;
        }

        public boolean isDisabled() {
            return disabled;
        }

        public boolean isHideNoSelection() {
            return hideNoSelection;
        }

        public String getSelectedClass() {
            return selectedClass;
        }

        public String getUnselectedClass() {
            return unselectedClass;
        }

    }

} // end of class HtmlBasicRenderer
