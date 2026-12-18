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

package com.sun.faces.renderkit.html_basic;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.faces.RIConstants;
import com.sun.faces.config.WebConfiguration;
import com.sun.faces.config.WebConfiguration.BooleanWebContextInitParameter;
import com.sun.faces.io.FastStringWriter;
import com.sun.faces.renderkit.RenderKitUtils;
import com.sun.faces.util.HtmlUtils;
import com.sun.faces.util.MessageUtils;

import jakarta.el.ValueExpression;
import jakarta.faces.FacesException;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.render.Renderer;

/**
 * <p>
 * <strong>HtmlResponseWriter</strong> is an Html specific implementation of the <code>ResponseWriter</code> abstract
 * class. Kudos to Adam Winer (Oracle) for much of this code.
 */
public class HtmlResponseWriter extends ResponseWriter {

    // Content Type for this Writer.
    //
    private String contentType = "text/html";

    // Character encoding of that Writer - this may be null
    // if the encoding isn't known.
    //
    private final String encoding;

    // Writer to use for output;
    //
    private Writer writer;

    // True when we need to close a start tag
    //
    private boolean closeStart;

    // Configuration flag regarding disableUnicodeEscaping
    //
    private WebConfiguration.DisableUnicodeEscaping disableUnicodeEscaping;

    // Flag to escape Unicode
    //
    private boolean escapeUnicode;

    // Flag to escape ISO-8859-1 codes
    //
    private boolean escapeIso;

    // True when we shouldn't be escaping output (basically,
    // inside of <script> and <style> elements). Note
    // that this will *not* be set for CDATA blocks - that's
    // instead the writingCdata flag
    //
    private boolean dontEscape;

    // flag to indicate we're writing a CDATA section
    private boolean writingCdata;

    // flat to indicate the current element is CDATA
    private boolean isCdata;

    // flag to indicate that we're writing a 'script' or 'style' element
    private boolean isScript;

    // flag to indicate that we're writing a 'style' element
    private boolean isStyle;

    // flag to indicate if we are within a script element
    private boolean withinScript;

    // flag to indicate if we are within a style element
    private boolean withinStyle;

    // flag to indicate that we're writing a 'src' attribute as part of
    // 'script' or 'style' element
    private boolean scriptOrStyleSrc;

    // flag to indicate if this is a partial response
    private final boolean isPartial;

    // flag to indicate if the content type is XHTML
    private boolean isXhtml;

    // HtmlResponseWriter to use when buffering is required
    private Writer origWriter;

    private final CDATAEndGuard cdataEndGuard;

    // Keep one instance of the script buffer per Writer
    private FastStringWriter scriptBuffer;
    private boolean scriptBufferedInCdata;
    private boolean withinXhtmlCdataWrapper;

    // Enables hiding of inlined script and style
    // elements from old browsers
    private Boolean isScriptHidingEnabled;

    // Enables scripts to be included in attribute values
    private final Boolean isScriptInAttributeValueEnabled;

    // Internal buffers used when outputting properly escaped CData information. Lazily allocated on first
    // CDATA/script/style write: a plain page never enters the writingCdata path, so eagerly allocating these
    // (~1.1KB) on every writer — and several writers are created per render — is pure allocation pressure.
    private final static int cdataBufferSize = 1024;
    private char[] cdataBuffer;
    private int cdataBufferLength = 0;
    // Secondary cdata buffer, used for writeText
    private final static int cdataTextBufferSize = 128;
    private char[] cdataTextBuffer;

    /**
     * The pass-through attributes of the element currently being started. This aliases the component's own map, so it
     * must never be mutated here; {@link #pushElementName} takes a copy for the one case that needs to drop a key.
     */
    private Map<String, Object> passthroughAttributes;

    // Internal buffer for to store the result of String.getChars() for
    // values passed to the writer as String to reduce the overhead
    // of String.charAt(). This buffer will be grown, if necessary, to
    // accomodate larger values.
    private char[] textBuffer = new char[128];

    // Markup fragments ("<name", "</name>", " name=\"") are composed here so that each reaches the writer in one call,
    // because every call passes through the state write-behind writer.
    private char[] markupBuffer = new char[64];

    private char[] charHolder = new char[1];
    private char lastScriptOrStyleTextChar;

    private Deque<String> elementNames;

    private static final String BREAKCDATA = "]]><![CDATA[";
    private static final char[] ESCAPEDSINGLEBRACKET = ("]" + BREAKCDATA).toCharArray();
    private static final char[] ESCAPEDLT = ("&lt;" + BREAKCDATA).toCharArray();
    private static final char[] ESCAPEDSTART = ("&lt;" + BREAKCDATA + "![").toCharArray();
    private static final char[] ESCAPEDEND = ("]" + BREAKCDATA + "]>").toCharArray();

    static final Pattern CDATA_START_SLASH_SLASH;

    static final Pattern CDATA_END_SLASH_SLASH;

    static final Pattern CDATA_START_SLASH_STAR;

    static final Pattern CDATA_END_SLASH_STAR;

    static {
        // At the beginning of a line, match // followed by any amount of
        // whitespace, followed by <![CDATA[
        CDATA_START_SLASH_SLASH = Pattern.compile("^//\\s*\\Q<![CDATA[\\E");

        // At the end of a line, match // followed by any amout of whitespace,
        // followed by ]]>
        CDATA_END_SLASH_SLASH = Pattern.compile("//\\s*\\Q]]>\\E$");

        // At the beginning of a line, match /* followed by any amout of
        // whitespace, followed by <![CDATA[, followed by any amount of whitespace,
        // followed by */
        CDATA_START_SLASH_STAR = Pattern.compile("^/\\*\\s*\\Q<![CDATA[\\E\\s*\\*/");

        // At the end of a line, match /* followed by any amount of whitespace,
        // followed by ]]> followed by any amount of whitespace, followed by */
        CDATA_END_SLASH_STAR = Pattern.compile("/\\*\\s*\\Q]]>\\E\\s*\\*/$");

    }

    // ------------------------------------------------------------ Constructors

    /**
     * Constructor sets the <code>ResponseWriter</code> and encoding, and enables script hiding by default.
     *
     * @param writer the <code>ResponseWriter</code>
     * @param contentType the content type.
     * @param encoding the character encoding.
     *
     * @throws jakarta.faces.FacesException the encoding is not recognized.
     */
    public HtmlResponseWriter(Writer writer, String contentType, String encoding) throws FacesException {
        this(writer, contentType, encoding, null, null, null, false);
    }

    /**
     * <p>
     * Constructor sets the <code>ResponseWriter</code> and encoding.
     * </p>
     *
     * <p>
     * The argument configPrefs is a map of configurable prefs that affect this instance's behavior. Supported keys are:
     * </p>
     *
     * <p>
     * BooleanWebContextInitParameter.EnableJSStyleHiding: <code>true</code> if the writer should attempt to hide JS from
     * older browsers
     * </p>
     *
     * @param writer the <code>ResponseWriter</code>
     * @param contentType the content type.
     * @param encoding the character encoding.
     *
     * @throws jakarta.faces.FacesException the encoding is not recognized.
     */
    public HtmlResponseWriter(Writer writer, String contentType, String encoding, Boolean isScriptHidingEnabled, Boolean isScriptInAttributeValueEnabled,
            WebConfiguration.DisableUnicodeEscaping disableUnicodeEscaping, boolean isPartial) throws FacesException {

        cdataEndGuard = isPartial ? writer instanceof CDATAEndGuard ? (CDATAEndGuard) writer : new CDATAEndGuard(writer) : null;
        this.writer = cdataEndGuard != null ? cdataEndGuard : writer;

        if (contentType != null) {
            this.contentType = contentType;
        }

        this.encoding = encoding;

        // init those configuration parameters not yet initialized
        WebConfiguration webConfig = null;
        if (isScriptHidingEnabled == null) {
            webConfig = getWebConfiguration(webConfig);
            isScriptHidingEnabled = null == webConfig ? BooleanWebContextInitParameter.EnableJSStyleHiding.getDefaultValue()
                    : webConfig.isOptionEnabled(BooleanWebContextInitParameter.EnableJSStyleHiding);
        }

        if (isScriptInAttributeValueEnabled == null) {
            webConfig = getWebConfiguration(webConfig);
            isScriptInAttributeValueEnabled = null == webConfig ? BooleanWebContextInitParameter.EnableScriptInAttributeValue.getDefaultValue()
                    : webConfig.isOptionEnabled(BooleanWebContextInitParameter.EnableScriptInAttributeValue);
        }

        if (disableUnicodeEscaping == null) {
            webConfig = getWebConfiguration(webConfig);
            disableUnicodeEscaping = WebConfiguration.DisableUnicodeEscaping
                    .getByValue(null == webConfig ? WebConfiguration.WebContextInitParameter.DisableUnicodeEscaping.getDefaultValue()
                            : webConfig.getOptionValue(WebConfiguration.WebContextInitParameter.DisableUnicodeEscaping));
            if (disableUnicodeEscaping == null) {
                disableUnicodeEscaping = WebConfiguration.DisableUnicodeEscaping.False;
            }
        }

        // and store them for later use
        this.isPartial = isPartial;
        this.isScriptHidingEnabled = isScriptHidingEnabled;
        this.isScriptInAttributeValueEnabled = isScriptInAttributeValueEnabled;
        this.disableUnicodeEscaping = disableUnicodeEscaping;

        // Check the character encoding
        if (!HtmlUtils.validateEncoding(encoding)) {
            throw new IllegalArgumentException(MessageUtils.getExceptionMessageString(MessageUtils.ENCODING_ERROR_MESSAGE_ID));
        }

        String charsetName = encoding.toUpperCase(Locale.ROOT);

        switch (disableUnicodeEscaping) {
        case True:
            // html escape noting (except the dangerous characters like "<>'" etc
            escapeUnicode = false;
            escapeIso = false;
            break;
        case False:
            // html escape any non-ascii character
            escapeUnicode = true;
            escapeIso = true;
            break;
        case Auto:
            // is stream capable of rendering unicode, do not escape
            escapeUnicode = !HtmlUtils.isUTFencoding(charsetName);
            // is stream capable of rendering unicode or iso-8859-1, do not escape
            escapeIso = !HtmlUtils.isISO8859_1encoding(charsetName) && !HtmlUtils.isUTFencoding(charsetName);
            break;
        }
    }

    private WebConfiguration getWebConfiguration(WebConfiguration webConfig) {
        if (webConfig != null) {
            return webConfig;
        }

        FacesContext context = FacesContext.getCurrentInstance();
        if (null != context) {
            ExternalContext extContext = context.getExternalContext();
            if (null != extContext) {
                webConfig = WebConfiguration.getInstance(extContext);
            }
        }
        return webConfig;
    }

    // -------------------------------------------------- Methods From Closeable

    /** Methods From <code>java.io.Writer</code> */

    @Override
    public void close() throws IOException {

        closeStartIfNecessary();
        writer.close();

    }

    // -------------------------------------------------- Methods From Flushable

    /**
     * Flush any buffered output to the contained writer.
     *
     * @throws IOException if an input/output error occurs.
     */
    @Override
    public void flush() throws IOException {
        // close any previously started element, if necessary
        closeStartIfNecessary();

    }

    // ---------------------------------------------------------- Public Methods

    /** @return the content type such as "text/html" for this ResponseWriter. */
    @Override
    public String getContentType() {
        return contentType;
    }

    /**
     * <p>
     * Create a new instance of this <code>ResponseWriter</code> using a different <code>Writer</code>.
     *
     * @param writer The <code>Writer</code> that will be used to create another <code>ResponseWriter</code>.
     */
    @Override
    public ResponseWriter cloneWithWriter(Writer writer) {
        try {
            Writer target = cdataEndGuard != null && writer == cdataEndGuard.out ? cdataEndGuard : writer;
            HtmlResponseWriter responseWriter = new HtmlResponseWriter(target, getContentType(), getCharacterEncoding(), isScriptHidingEnabled,
                    isScriptInAttributeValueEnabled, disableUnicodeEscaping, isPartial);
            responseWriter.dontEscape = dontEscape;
            responseWriter.writingCdata = writingCdata;
            responseWriter.withinScript = withinScript;
            responseWriter.withinStyle = withinStyle;
            responseWriter.lastScriptOrStyleTextChar = lastScriptOrStyleTextChar;
            responseWriter.withinXhtmlCdataWrapper = withinXhtmlCdataWrapper || closeStart && opensXhtmlCdataWrapper();
            return responseWriter;

        } catch (FacesException e) {
            // This should never happen
            throw new IllegalStateException();
        }
    }

    /** Output the text for the end of a document. */
    @Override
    public void endDocument() throws IOException {

        /*
         * If the FastStringWriter is kept because of an error in <script> writing we get it here and write out the result. See
         * issue #3473
         */
        if (writer instanceof FastStringWriter) {
            FastStringWriter fastStringWriter = (FastStringWriter) writer;
            String result = fastStringWriter.getBuffer().toString();
            fastStringWriter.reset();
            writer = origWriter;
            writer.write(result);
        }

        writer.flush();

    }

    /**
     * <p>
     * Write the end of an element. This method will first close any open element created by a call to
     * <code>startElement()</code>.
     *
     * @param name Name of the element to be ended
     *
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>name</code> is <code>null</code>
     */
    @Override
    public void endElement(String name) throws IOException {

        if (name == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "name"));
        }

        ElementKind kind = ElementKind.of(name);
        lastScriptOrStyleTextChar = 0;

        // Keep track when we are exiting a script or style element for escaping purposes.
        if (kind == ElementKind.SCRIPT) {
            withinScript = false;
        } else if (kind == ElementKind.STYLE) {
            withinStyle = false;
        }

        // always turn escaping back on once an element ends
        if (!withinScript && !withinStyle) {
            dontEscape = false;
        }

        isXhtml = getContentType().equals(RIConstants.XHTML_CONTENT_TYPE);

        if (isScriptOrStyle(kind) && !scriptOrStyleSrc && writer instanceof FastStringWriter) {
            String result = ((FastStringWriter) writer).getBuffer().toString();
            writer = origWriter;

            if (result != null) {
                String trim = result.trim();
                if (isXhtml) {
                    if (isScript) {
                        Matcher cdataStartSlashSlash = CDATA_START_SLASH_SLASH.matcher(trim), cdataEndSlashSlash = CDATA_END_SLASH_SLASH.matcher(trim),
                                cdataStartSlashStar = CDATA_START_SLASH_STAR.matcher(trim), cdataEndSlashStar = CDATA_END_SLASH_STAR.matcher(trim);
                        int trimLen = trim.length(), start, end;
                        // case 1 start is // end is //
                        if (cdataStartSlashSlash.find() && cdataEndSlashSlash.find()) {
                            start = cdataStartSlashSlash.end() - cdataStartSlashSlash.start();
                            end = trimLen - (cdataEndSlashSlash.end() - cdataEndSlashSlash.start());
                            writer.write(trim.substring(start, end));
                        }
                        // case 2 start is // end is /* */
                        else if (null != cdataStartSlashSlash.reset() && cdataStartSlashSlash.find() && cdataEndSlashStar.find()) {
                            start = cdataStartSlashSlash.end() - cdataStartSlashSlash.start();
                            end = trimLen - (cdataEndSlashStar.end() - cdataEndSlashStar.start());
                            writer.write(trim.substring(start, end));
                        }
                        // case 3 start is /* */ end is /* */
                        else if (cdataStartSlashStar.find() && null != cdataEndSlashStar.reset() && cdataEndSlashStar.find()) {
                            start = cdataStartSlashStar.end() - cdataStartSlashStar.start();
                            end = trimLen - (cdataEndSlashStar.end() - cdataEndSlashStar.start());
                            writer.write(trim.substring(start, end));
                        }
                        // case 4 start is /* */ end is //
                        else if (null != cdataStartSlashStar.reset() && cdataStartSlashStar.find()
                                && null != cdataEndSlashStar.reset() && cdataEndSlashSlash.find()) {
                            start = cdataStartSlashStar.end() - cdataStartSlashStar.start();
                            end = trimLen - (cdataEndSlashSlash.end() - cdataEndSlashSlash.start());
                            writer.write(trim.substring(start, end));
                        }
                        // case 5 no commented out cdata present.
                        else {
                            writer.write(result);
                        }
                    } else {
                        if (trim.startsWith("<![CDATA[") && trim.endsWith("]]>")) {
                            writer.write(trim.substring(9, trim.length() - 3));
                        } else {
                            writer.write(result);
                        }
                    }
                } else {
                    if (trim.startsWith("<!--") && trim.endsWith("//-->")) {
                        writer.write(trim.substring(4, trim.length() - 5));
                    } else {
                        writer.write(result);
                    }
                }
            }
            if (isXhtml) {
                if (!writingCdata) {
                    if (isScript) {
                        writer.write("\n//]]>\n");
                    } else {
                        writer.write("\n]]>\n");
                    }
                    withinXhtmlCdataWrapper = false;
                }
            } else {
                if (isScriptHidingEnabled) {
                    writer.write("\n//-->\n");
                }
            }
        }

        if (!withinScript || isScript) {
            isScript = false;
        } else if (!withinStyle || isStyle) {
            isStyle = false;
        }
        // always turn escaping back on once an element ends
        if (!withinScript && !withinStyle) {
            dontEscape = false;
        }

        if (kind == ElementKind.CDATA) {
            endCDATA();
            return;
        }
        // See if we need to close the start of the last element
        if (closeStart) {
            boolean isEmptyElement = HtmlUtils.isEmptyElement(name);

            // Tricky: we need to use the writer ivar here, rather than the
            // one from the FacesContext because we don't want
            // spurious /> characters to appear in the output.
            writePassThroughAttributesInline();
            clearPassthroughAttributes();
            if (isEmptyElement) {
                writer.write(" />");
                closeStart = false;
                popElementName(name);
                return;
            }
            writer.write('>');
            closeStart = false;
        }

        writeEndTag(popElementName(name));

    }

    /**
     * @return the character encoding, such as "ISO-8859-1" for this ResponseWriter. Refer to:
     * <a href="http://www.iana.org/assignments/character-sets">theIANA</a> for a list of character encodings.
     */
    @Override
    public String getCharacterEncoding() {

        return encoding;

    }

    /**
     * <p>
     * Write the text that should begin a response.
     * </p>
     *
     * @throws IOException if an input/output error occurs
     */
    @Override
    public void startDocument() throws IOException {

        // do nothing;

    }

    /**
     * <p>
     * Write the start of an element, up to and including the element name. Clients call <code>writeAttribute()</code> or
     * <code>writeURIAttribute()</code> methods to add attributes after calling this method.
     *
     * @param name Name of the starting element
     * @param componentForElement The UIComponent instance that applies to this element. This argument may be
     * <code>null</code>.
     *
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>name</code> is <code>null</code>
     */
    @Override
    public void startElement(String name, UIComponent componentForElement) throws IOException {

        if (name == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "name"));
        }

        ElementKind kind = ElementKind.of(name);

        // Keep track if we are in either a script or style element so we know we do not want to escape.
        if (kind == ElementKind.SCRIPT) {
            withinScript = true;
        } else if (kind == ElementKind.STYLE) {
            withinStyle = true;
        }

        closeStartIfNecessary();
        isScriptOrStyle(kind);
        scriptOrStyleSrc = false;
        lastScriptOrStyleTextChar = 0;
        if (kind == ElementKind.CDATA) {
            isCdata = true;
            startCDATA();
            return;
        } else if (writingCdata) {
            // starting an element within a cdata section,
            // keep escaping disabled
            isCdata = false;
            writingCdata = true;
        }

        if (null != componentForElement) {
            Map<String, Object> passThroughAttrs = componentForElement.getPassThroughAttributes(false);
            if (null != passThroughAttrs && !passThroughAttrs.isEmpty()) {
                Map<String, Object> combinedPassThroughAttrs = kind == ElementKind.SCRIPT ? null
                        : RenderKitUtils.getCombinedPassThroughAttributes(componentForElement);
                considerPassThroughAttributes(combinedPassThroughAttrs != null ? combinedPassThroughAttrs : passThroughAttrs);
            }
        }

        writeStartTagOpen(pushElementName(name));

        closeStart = true;

    }

    /**
     * Starts a CDATA block. Nested blocks are not allowed.
     *
     * @since 2.0
     * @throws IOException on a read/write error
     * @throws IllegalStateException If startCDATA is called a second time before endCDATA.
     */
    // RELEASE_PENDING_2_1 edburns, rogerk - need to expand on this description.
    @Override
    public void startCDATA() throws IOException {
        if (writingCdata) {
            throw new IllegalStateException("CDATA tags may not nest");
        }
        closeStartIfNecessary();
        flushScriptBufferThroughGuard();
        writingCdata = true;
        writer.write("<![CDATA[");
        if (cdataEndGuard != null) {
            cdataEndGuard.startSection();
        }
        closeStart = false;
    }

    /**
     * Closes the CDATA block.
     *
     * @since 2.0
     * @throws IOException
     */
    // RELEASE_PENDING_2_1 edburns, rogerk - need to expand on this description.
    @Override
    public void endCDATA() throws IOException {
        closeStartIfNecessary();
        flushScriptBufferThroughGuard();
        if (cdataEndGuard != null) {
            cdataEndGuard.endSection();
        }
        writer.write("]]>");
        writingCdata = false;
    }

    @Override
    public void write(char[] cbuf) throws IOException {
        closeStartIfNecessary();
        writer.write(cbuf);

        if (dontEscape && cbuf.length > 0) {
            lastScriptOrStyleTextChar = cbuf[cbuf.length - 1];
        }
    }

    @Override
    public void write(int c) throws IOException {
        closeStartIfNecessary();
        writer.write(c);

        if (dontEscape) {
            lastScriptOrStyleTextChar = (char) c;
        }
    }

    @Override
    public void write(String str) throws IOException {
        closeStartIfNecessary();
        writer.write(str);

        if (dontEscape && !str.isEmpty()) {
            lastScriptOrStyleTextChar = str.charAt(str.length() - 1);
        }
    }

    @Override
    public void write(char[] cbuf, int off, int len) throws IOException {
        closeStartIfNecessary();
        writer.write(cbuf, off, len);

        if (dontEscape && len > 0) {
            lastScriptOrStyleTextChar = cbuf[off + len - 1];
        }
    }

    @Override
    public void write(String str, int off, int len) throws IOException {
        closeStartIfNecessary();
        writer.write(str, off, len);

        if (dontEscape && len > 0) {
            lastScriptOrStyleTextChar = str.charAt(off + len - 1);
        }
    }

    /**
     * <p>
     * Write a properly escaped attribute name and the corresponding value. The value text will be converted to a String if
     * necessary. This method may only be called after a call to <code>startElement()</code>, and before the opened element
     * has been closed.
     * </p>
     *
     * @param name Attribute name to be added
     * @param value Attribute value to be added
     * @param componentPropertyName The name of the component property to which this attribute argument applies. This
     * argument may be <code>null</code>.
     *
     * @throws IllegalStateException if this method is called when there is no currently open element
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>name</code> is <code>null</code>
     */
    @Override
    public void writeAttribute(String name, Object value, String componentPropertyName) throws IOException {
        if (name == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "name"));
        }
        if (value == null) {
            return;
        }

        if (isCdata) {
            return;
        }

        if (containsPassThroughAttribute(name)) {
            return;
        }

        if (name.equalsIgnoreCase("src") && isScriptOrStyle()) {
            scriptOrStyleSrc = true;
        }

        Class<?> valueClass = value.getClass();

        // Output Boolean values specially
        if (valueClass == Boolean.class) {
            if (Boolean.TRUE.equals(value)) {
                // NOTE: HTML 4.01 states that boolean attributes
                // may legally take a single value which is the
                // name of the attribute itself or appear using
                // minimization.
                // http://www.w3.org/TR/html401/intro/sgmltut.html#h-3.3.4.2
                writeMinimizedBooleanAttribute(name);
            }
        } else {
            writeAttributeStart(name);
            // write the attribute value
            String val = value.toString();
            ensureTextBufferCapacity(val);
            HtmlUtils.writeAttribute(writer, escapeUnicode, escapeIso, val, textBuffer, isScriptInAttributeValueEnabled, isPartial);
            writer.write('"');
        }

    }

    /**
     * <p>
     * Write a comment string containing the specified text. The text will be converted to a String if necessary. If there
     * is an open element that has been created by a call to <code>startElement()</code>, that element will be closed first.
     * </p>
     *
     * @param comment Text content of the comment
     *
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>comment</code> is <code>null</code>
     */
    @Override
    public void writeComment(Object comment) throws IOException {
        if (comment == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID));
        }

        if (writingCdata) {
            return;
        }

        closeStartIfNecessary();
        
        // Don't include a trailing space after the '<!--'
        // or a leading space before the '-->' to support
        // IE conditional commentsoth
        writer.write("<!--");
        String str = comment.toString();
        ensureTextBufferCapacity(str);
        HtmlUtils.writeText(writer, true, true, str, textBuffer, isPartial);
        writer.write("-->");

    }

    /**
     * <p>
     * Write a properly escaped single character, If there is an open element that has been created by a call to
     * <code>startElement()</code>, that element will be closed first.
     * </p>
     * 
     * <p>
     * All angle bracket occurrences in the argument must be escaped using the &amp;gt; &amp;lt; syntax.
     * </p>
     *
     * @param text Text to be written
     *
     * @throws IOException if an input/output error occurs
     */
    public void writeText(char text) throws IOException {
        closeStartIfNecessary();
        
        if (dontEscape) {
            writeScriptOrStyleText(String.valueOf(text));
        } else if (isPartial || !writingCdata) {
            charHolder[0] = text;
            HtmlUtils.writeText(writer, escapeUnicode, escapeIso, charHolder, isPartial);
        } else { // if writingCdata
            assert writingCdata;
            charHolder[0] = text;
            writeEscaped(charHolder, 0, 1);
        }

    }

    /**
     * <p>
     * Write properly escaped text from a character array. The output from this command is identical to the invocation:
     * <code>writeText(c, 0, c.length)</code>. If there is an open element that has been created by a call to
     * <code>startElement()</code>, that element will be closed first.
     * </p>
     * 
     * <p>
     * All angle bracket occurrences in the argument must be escaped using the &amp;gt; &amp;lt; syntax.
     * </p>
     *
     * @param text Text to be written
     *
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>text</code> is <code>null</code>
     */
    public void writeText(char[] text) throws IOException {
        if (text == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "text"));
        }
        
        closeStartIfNecessary();

        if (text.length == 0) return;

        if (dontEscape) {
            writeScriptOrStyleText(new String(text));
        } else if (isPartial || !writingCdata) {
            HtmlUtils.writeText(writer, escapeUnicode, escapeIso, text, isPartial);
        } else { // if writingCdata
            assert writingCdata;
            writeEscaped(text, 0, text.length);
        }

    }

    /**
     * <p>
     * Write a properly escaped object. The object will be converted to a String if necessary. If there is an open element
     * that has been created by a call to <code>startElement()</code>, that element will be closed first.
     * </p>
     *
     * @param text Text to be written
     * @param componentPropertyName The name of the component property to which this text argument applies. This argument
     * may be <code>null</code>.
     *
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>text</code> is <code>null</code>
     */
    @Override
    public void writeText(Object text, String componentPropertyName) throws IOException {

        if (text == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "text"));
        }
        closeStartIfNecessary();
        String textStr = text.toString();

        if (textStr.length() == 0) return;

        if (dontEscape) {
            writeScriptOrStyleText(textStr);
        } else if (isPartial || !writingCdata) {
            ensureTextBufferCapacity(textStr);
            HtmlUtils.writeText(writer, escapeUnicode, escapeIso, textStr, textBuffer, isPartial);
        } else { // if writingCdata
            assert writingCdata;
            int textLen = textStr.length();
            if (textLen > cdataTextBufferSize) {
                writeEscaped(textStr.toCharArray(), 0, textLen);
            } else if (textLen >= 16) { // >16, < cdataTextBufferSize
                char[] buf = cdataTextBuffer();
                textStr.getChars(0, textLen, buf, 0);
                writeEscaped(buf, 0, textLen);
            } else { // <16
                char[] buf = cdataTextBuffer();
                for (int i = 0; i < textLen; i++) {
                    buf[i] = textStr.charAt(i);
                }
                writeEscaped(buf, 0, textLen);
            }
        }
    }

    /**
     * <p>
     * Write properly escaped text from a character array. If there is an open element that has been created by a call to
     * <code>startElement()</code>, that element will be closed first.
     * </p>
     * 
     * <p>
     * All angle bracket occurrences in the argument must be escaped using the &amp;gt; &amp;lt; syntax.
     * </p>
     *
     * @param text Text to be written
     * @param off Starting offset (zero-relative)
     * @param len Number of characters to be written
     *
     * @throws IndexOutOfBoundsException if the calculated starting or ending position is outside the bounds of the
     * character array
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>text</code> is <code>null</code>
     */
    @Override
    public void writeText(char[] text, int off, int len) throws IOException {

        if (text == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "text"));
        }
        if (off < 0 || off > text.length || len < 0 || len > text.length) {
            throw new IndexOutOfBoundsException();
        }
        closeStartIfNecessary();

        // optimize away zero length write, called by Facelets to close tags
        if (len == 0) {
            return;
        }

        if (dontEscape) {
            writeScriptOrStyleText(new String(text, off, len));
        } else if (isPartial || !writingCdata) {
            HtmlUtils.writeText(writer, escapeUnicode, escapeIso, text, off, len, isPartial);
        } else { // if (writingCdata)
            assert writingCdata;
            writeEscaped(text, off, len);
        }

    }

    /**
     * <p>
     * Write a properly encoded URI attribute name and the corresponding value. The value text will be converted to a String
     * if necessary). This method may only be called after a call to <code>startElement()</code>, and before the opened
     * element has been closed.
     * </p>
     *
     * @param name Attribute name to be added
     * @param value Attribute value to be added
     * @param componentPropertyName The name of the component property to which this attribute argument applies. This
     * argument may be <code>null</code>.
     *
     * @throws IllegalStateException if this method is called when there is no currently open element
     * @throws IOException if an input/output error occurs
     * @throws NullPointerException if <code>name</code> or <code>value</code> is <code>null</code>
     */
    @Override
    public void writeURIAttribute(String name, Object value, String componentPropertyName) throws IOException {
        if (null != name && containsPassThroughAttribute(name)) {
            return;
        }
        writeURIAttributeIgnoringPassThroughAttributes(name, value, componentPropertyName, false);

    }

    private void writeURIAttributeIgnoringPassThroughAttributes(String name, Object value, String componentPropertyName, boolean isPassthrough)
            throws IOException {

        if (name == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "name"));
        }
        if (value == null) {
            throw new NullPointerException(MessageUtils.getExceptionMessageString(MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID, "value"));
        }

        if (isCdata) {
            return;
        }

        if (name.equals(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY)) {
            return;
        }

        if (name.equalsIgnoreCase("src") && isScriptOrStyle()) {
            scriptOrStyleSrc = true;
        }

        writeAttributeStart(name);

        String stringValue = value.toString();
        ensureTextBufferCapacity(stringValue);
        if (HtmlUtils.isScriptURL(stringValue) || isPassthrough) {
            HtmlUtils.writeAttribute(writer, escapeUnicode, escapeIso, stringValue, textBuffer, isScriptInAttributeValueEnabled, isPartial);
        } else {
            HtmlUtils.writeURL(writer, stringValue, textBuffer, encoding);
        }

        writer.write('"');

    }

    // --------------------------------------------------------- Private Methods

    private char[] markupBuffer(int length) {
        if (markupBuffer.length < length) {
            markupBuffer = new char[Math.max(length, markupBuffer.length * 2)];
        }
        return markupBuffer;
    }

    private void writeStartTagOpen(String name) throws IOException {
        int length = name.length();
        char[] buffer = markupBuffer(length + 1);
        buffer[0] = '<';
        name.getChars(0, length, buffer, 1);
        writer.write(buffer, 0, length + 1);
    }

    private void writeEndTag(String name) throws IOException {
        int length = name.length();
        char[] buffer = markupBuffer(length + 3);
        buffer[0] = '<';
        buffer[1] = '/';
        name.getChars(0, length, buffer, 2);
        buffer[length + 2] = '>';
        writer.write(buffer, 0, length + 3);
    }

    private void writeAttributeStart(String name) throws IOException {
        int length = name.length();
        char[] buffer = markupBuffer(length + 3);
        buffer[0] = ' ';
        name.getChars(0, length, buffer, 1);
        buffer[length + 1] = '=';
        buffer[length + 2] = '"';
        writer.write(buffer, 0, length + 3);
    }

    private void writeMinimizedBooleanAttribute(String name) throws IOException {
        int length = name.length();
        char[] buffer = markupBuffer(2 * length + 4);
        buffer[0] = ' ';
        name.getChars(0, length, buffer, 1);
        buffer[length + 1] = '=';
        buffer[length + 2] = '"';
        name.getChars(0, length, buffer, length + 3);
        buffer[2 * length + 3] = '"';
        writer.write(buffer, 0, 2 * length + 4);
    }

    private void ensureTextBufferCapacity(String source) {
        int len = source.length();
        if (textBuffer.length < len) {
            textBuffer = new char[len * 2];
        }
    }

    /**
     * This method automatically closes a previous element (if not already closed).
     *
     * @throws IOException if an error occurs writing
     */
    private void closeStartIfNecessary() throws IOException {

        if (closeStart) {
            writePassThroughAttributesInline();
            clearPassthroughAttributes();
            writer.write('>');
            closeStart = false;
            if (isScriptOrStyle() && !scriptOrStyleSrc) {
                isXhtml = getContentType().equals(RIConstants.XHTML_CONTENT_TYPE);
                if (opensXhtmlCdataWrapper()) {
                    if (isScript) {
                        writer.write("\n//<![CDATA[\n");
                    } else {
                        writer.write("\n<![CDATA[\n");
                    }
                    withinXhtmlCdataWrapper = true;
                } else if (!isXhtml && isScriptHidingEnabled) {
                    writer.write("\n<!--\n");
                }
                origWriter = writer;
                if (scriptBuffer == null) {
                    scriptBuffer = new FastStringWriter(1024);
                }
                scriptBuffer.reset();
                writer = scriptBuffer;
                scriptBufferedInCdata = writingCdata;
                isScript = false;
                isStyle = false;
            }
        }

    }

    private void considerPassThroughAttributes(Map<String, Object> attributes) {
        assert null != attributes && !attributes.isEmpty();

        if (null != passthroughAttributes) {
            throw new IllegalStateException("Error, this method should only be called once per instance.");
        }
        passthroughAttributes = attributes;
    }

    private boolean containsPassThroughAttribute(String attrName) {
        boolean result = false;
        if (null != passthroughAttributes) {
            result = passthroughAttributes.containsKey(attrName);
        }
        return result;
    }

    private void clearPassthroughAttributes() {
        passthroughAttributes = null;
    }

    /**
     * Emit any pass-through attributes inline just before the {@code >} closing the start tag,
     * so they appear AFTER all regular {@code writeAttribute}/{@code writeURIAttribute} output
     * in the rendered tag ({@code <el regular_attrs passthrough_attrs>}).
     */
    private void writePassThroughAttributesInline() throws IOException {
        if (passthroughAttributes == null || passthroughAttributes.isEmpty()) {
            return;
        }
        FacesContext context = FacesContext.getCurrentInstance();
        for (Map.Entry<String, Object> entry : passthroughAttributes.entrySet()) {
            Object valObj = entry.getValue();
            String val = getAttributeValue(context, valObj);
            String key = entry.getKey();
            if (val != null) {
                writeURIAttributeIgnoringPassThroughAttributes(key, val, key, true);
            }
        }
    }

    private String getAttributeValue(FacesContext context, Object valObj) {
        String val;
        if (valObj instanceof ValueExpression) {
            Object result = ((ValueExpression) valObj).getValue(context.getELContext());
            val = result != null ? result.toString() : null;
        } else {
            val = valObj.toString();
        }
        return val;
    }

    private String pushElementName(String original) {

        if (original.equals("option")) {
            if (elementNames == null) {
                elementNames = new ArrayDeque<>();
            }
            elementNames.push(original);
            return original;
        }

        String name = getElementName(original);

        if (containsPassThroughAttribute(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY)) {
            if (passthroughAttributes.size() == 1) {
                passthroughAttributes = null;
            } else {
                passthroughAttributes = new LinkedHashMap<>(passthroughAttributes);
                passthroughAttributes.remove(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY);
            }
        }

        if (!original.equals(name) || elementNames != null) {
            if (elementNames == null) {
                elementNames = new ArrayDeque<>();
            }
            elementNames.push(name);
        }
        return name;
    }

    private String popElementName(String original) {
        if (elementNames == null || elementNames.isEmpty()) {
            return original;
        }
        return elementNames.pop();
    }

    private String getElementName(String name) {
        // The passthrough localName applies only to the element itself, never to framework-generated
        // <script>/<style> elements (e.g. the CSP behavior-listener script written by renderScript()
        // for a passthrough element that holds a client behavior such as f:ajax).
        ElementKind kind = ElementKind.of(name);
        if (kind != ElementKind.SCRIPT && kind != ElementKind.STYLE
                && containsPassThroughAttribute(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY)) {
            FacesContext context = FacesContext.getCurrentInstance();

            String elementName = getAttributeValue(context, passthroughAttributes.get(Renderer.PASSTHROUGH_RENDERER_LOCALNAME_KEY));
            if (elementName != null && elementName.trim().length() > 0) {
                return elementName;
            }
        }
        return name;
    }

    private boolean isScriptOrStyle(ElementKind kind) {
        if (kind == ElementKind.SCRIPT) {
            isScript = true;
            dontEscape = true;
        } else if (kind == ElementKind.STYLE) {
            isStyle = true;
            dontEscape = true;
        } else {
            isScript = false;
            isStyle = false;
            if (!withinScript && !withinStyle) {
                dontEscape = false;
            }
        }

        return isScript || isStyle;
    }

    private boolean isScriptOrStyle() {
        return isScript || isStyle;
    }

    /**
     * Whether closing the pending start tag opens the CDATA section this writer encloses the text of a script or style
     * element of an XHTML page in.
     */
    private boolean opensXhtmlCdataWrapper() {
        return isScriptOrStyle() && !scriptOrStyleSrc && !writingCdata && getContentType().equals(RIConstants.XHTML_CONTENT_TYPE);
    }

    /**
     * Coarse element-name classification used by start/end element handling. Classifying once
     * up-front lets the rest of the method dispatch via {@code kind ==} checks instead of
     * repeated case-insensitive name comparisons.
     */
    private enum ElementKind {
        SCRIPT, STYLE, CDATA, OTHER;

        static ElementKind of(String name) {
            switch (name.length()) {
            case 5:
                if (name.equalsIgnoreCase("style")) {
                    return STYLE;
                }
                if (name.equalsIgnoreCase("cdata")) {
                    return CDATA;
                }
                return OTHER;
            case 6:
                if (name.equalsIgnoreCase("script")) {
                    return SCRIPT;
                }
                return OTHER;
            default:
                return OTHER;
            }
        }
    }

    /*
     * Method to escape all CDATA instances in a character array, then write to writer.
     *
     * This method looks for occurrences of "<![" and "]]>"
     */
    private void writeEscaped(char[] cbuf, int offset, int length) throws IOException {
        if (cbuf == null || cbuf.length == 0 || length == 0) {
            return;
        }

        if (offset < 0 || length < 0 || offset + length > cbuf.length) {
            throw new IndexOutOfBoundsException("off < 0 || len < 0 || off + len > cbuf.length");
        }

        // Single char case
        if (length == 1) {
            if (cbuf[offset] == '<') {
                appendBuffer(ESCAPEDLT);
            } else if (cbuf[offset] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[offset]);
            }
            flushBuffer();
            return;
        }
        // two char case
        if (length == 2) {
            if (cbuf[offset] == '<' && cbuf[offset + 1] == '!') {
                appendBuffer(ESCAPEDLT);
                appendBuffer(cbuf[offset + 1]);
            } else if (cbuf[offset] == ']' && cbuf[offset + 1] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[offset]);
                appendBuffer(cbuf[offset + 1]);
            }
            flushBuffer();
            return;
        }
        // > 2 char case
        int end = offset + length;
        int i = offset;
        for (; i < end - 2; i++) {
            if (cbuf[i] == '<' && cbuf[i + 1] == '!' && cbuf[i + 2] == '[') {
                appendBuffer(ESCAPEDSTART);
                i += 2;
            } else if (cbuf[i] == ']' && cbuf[i + 1] == ']' && cbuf[i + 2] == '>') {
                appendBuffer(ESCAPEDEND);
                i += 2;
            } else {
                appendBuffer(cbuf[i]);
            }
        }
        for (; i < end; i++) {
            if (cbuf[i] == '<') {
                appendBuffer(ESCAPEDLT);
            } else if (cbuf[i] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[i]);
            }
        }
        flushBuffer();
    }

    /*
     * append a character array to the cdatabuffer
     */
    private void appendBuffer(char[] cbuf) throws IOException {
        if (cbuf.length + cdataBufferLength >= cdataBufferSize) {
            flushBuffer();
        }
        if (cbuf.length >= cdataBufferSize) { // bigger than the buffer, direct write
            writer.write(cbuf);
        }
        System.arraycopy(cbuf, 0, cdataBuffer(), cdataBufferLength, cbuf.length);
        cdataBufferLength = cdataBufferLength + cbuf.length;
    }

    /*
     * append a character to the cdatabuffer
     */
    private void appendBuffer(char c) throws IOException {
        if (cdataBufferLength + 1 >= cdataBufferSize) {
            flushBuffer();
        }
        cdataBuffer()[cdataBufferLength] = c;
        cdataBufferLength++;
    }

    /*
     * lazily-allocated CDATA buffers; only touched on the writingCdata path
     */
    private char[] cdataBuffer() {
        if (cdataBuffer == null) {
            cdataBuffer = new char[cdataBufferSize];
        }
        return cdataBuffer;
    }

    private char[] cdataTextBuffer() {
        if (cdataTextBuffer == null) {
            cdataTextBuffer = new char[cdataTextBufferSize];
        }
        return cdataTextBuffer;
    }

    /*
     * The guard only sees buffered script or style text once it is flushed, so flush the text of a script or style
     * started within a CDATA section before the CDATA section state of the guard changes.
     */
    private void flushScriptBufferThroughGuard() throws IOException {
        if (cdataEndGuard != null && writer == scriptBuffer && scriptBufferedInCdata) {
            origWriter.write(scriptBuffer.getBuffer().toString());
            scriptBuffer.reset();
        }
    }

    /*
     * flush the cdatabuffer to the writer
     */
    private void flushBuffer() throws IOException {
        if (cdataBufferLength == 0) {
            return;
        }
        writer.write(cdataBuffer, 0, cdataBufferLength);
        cdataBufferLength = 0;
    }

    /**
     * Write text within a script or style element. Such text is not escaped as HTML, because the user agent does not
     * unescape it. Only the end tag of the element itself, {@code </script} or {@code </style} in any case, is escaped as
     * {@code <\/}, so that no text can end the element; within a script string or a style string that means the same. The
     * end tag is also escaped when it is split over several texts, and when a text ends in a part of it, because the next
     * text may complete it. Within the CDATA section this writer opens around the text on an XHTML page, a
     * {@code >} after a {@code ]} is also split over two sections, see {@link #splitCdataSectionEnds(String, char)}.
     */
    private void writeScriptOrStyleText(String text) throws IOException {
        char previous = lastScriptOrStyleTextChar;
        String escaped = escapeEndTagOpenings(text);

        if (writingCdata) {
            writeUnescapedCData(escaped.toCharArray(), 0, escaped.length());
        } else if (withinXhtmlCdataWrapper) {
            writer.write(splitCdataSectionEnds(escaped, previous));
        } else {
            writer.write(escaped);
        }
    }

    /**
     * Splits the text over two CDATA sections before every {@code >} which follows a {@code ]}, also when the given
     * previous char, the last one of the preceding text, is that {@code ]}. The XML parser joins the sections again.
     */
    private static String splitCdataSectionEnds(String text, char previous) {
        if (text.isEmpty()) {
            return text;
        }

        StringBuilder split = null;
        int copied = 0;
        int greaterThan = previous == ']' && text.charAt(0) == '>' ? 0 : nextCdataSectionEnd(text, 0);

        while (greaterThan >= 0) {
            if (split == null) {
                split = new StringBuilder(text.length() + BREAKCDATA.length());
            }

            split.append(text, copied, greaterThan).append(BREAKCDATA);
            copied = greaterThan;
            greaterThan = nextCdataSectionEnd(text, greaterThan + 1);
        }

        return split == null ? text : split.append(text, copied, text.length()).toString();
    }

    private static int nextCdataSectionEnd(String text, int fromIndex) {
        int bracket = text.indexOf("]>", fromIndex);
        return bracket < 0 ? -1 : bracket + 1;
    }

    private String escapeEndTagOpenings(String text) {
        if (text.isEmpty()) {
            return text;
        }

        String elementName = withinScript ? "script" : "style";
        StringBuilder escaped = null;
        int copied = 0;
        int slash = lastScriptOrStyleTextChar == '<' && text.charAt(0) == '/' ? 0 : nextEndTagSlash(text, 0);

        while (slash >= 0) {
            if (startsWithEndTagName(text, slash + 1, elementName)) {
                if (escaped == null) {
                    escaped = new StringBuilder(text.length() + 1);
                }

                escaped.append(text, copied, slash).append('\\');
                copied = slash;
            }

            slash = nextEndTagSlash(text, slash + 1);
        }

        lastScriptOrStyleTextChar = text.charAt(text.length() - 1);
        return escaped == null ? text : escaped.append(text, copied, text.length()).toString();
    }

    private static int nextEndTagSlash(String text, int fromIndex) {
        int endTagOpening = text.indexOf("</", fromIndex);
        return endTagOpening < 0 ? -1 : endTagOpening + 1;
    }

    private static boolean startsWithEndTagName(String text, int index, String elementName) {
        return text.regionMatches(true, index, elementName, 0, Math.min(elementName.length(), text.length() - index));
    }

    /**
     * When writing un-escaped CDATA, "]]>" sequence still has to be escaped by breaking CDATA block.
     */
    private void writeUnescapedCData(char[] cbuf, int offset, int length) throws IOException {
        if (cdataEndGuard != null && (writer != scriptBuffer || scriptBufferedInCdata)) {
            writer.write(cbuf, offset, length);
            return;
        }

        // single char case
        if (length == 1) {
            if (cbuf[offset] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[offset]);
            }
            flushBuffer();
            return;
        }

        // two char case
        if (length == 2) {
            if (cbuf[offset] == ']' && cbuf[offset + 1] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[offset]);
                appendBuffer(cbuf[offset + 1]);
            }
            flushBuffer();
            return;
        }

        // > 2 char case
        int end = offset + length;
        int i = offset;
        for (; i < end - 2; i++) {
            if (cbuf[i] == ']' && cbuf[i + 1] == ']' && cbuf[i + 2] == '>') {
                appendBuffer(ESCAPEDEND);
                i += 2;
            } else {
                appendBuffer(cbuf[i]);
            }
        }
        for (; i < end; i++) {
            if (cbuf[i] == ']') {
                appendBuffer(ESCAPEDSINGLEBRACKET);
            } else {
                appendBuffer(cbuf[i]);
            }
        }
        flushBuffer();
    }

    /**
     * Splits each CDATA end sequence written while a CDATA section is open over two CDATA sections, also when the
     * sequence is spread over several write calls.
     */
    private static final class CDATAEndGuard extends Writer {

        private static final String SPLIT_CDATA_END = "]]><![CDATA[";
        private static final int CDATA_END_BRACKETS = 2;
        private static final char NO_CHAR = '\0';

        private final Writer out;
        private boolean inSection;
        private int trailingBrackets;

        CDATAEndGuard(Writer out) {
            this.out = out;
        }

        void startSection() {
            inSection = true;
            trailingBrackets = 0;
        }

        void endSection() {
            inSection = false;
        }

        @Override
        public void write(int c) throws IOException {
            if (inSection) {
                if (c == '>' && isPrecededByCDATAEndBrackets(0, NO_CHAR, NO_CHAR)) {
                    out.write(SPLIT_CDATA_END);
                }
                updateTrailingBrackets(1, (char) c, NO_CHAR);
            }
            out.write(c);
        }

        @Override
        public void write(char[] cbuf, int off, int len) throws IOException {
            if (!inSection) {
                out.write(cbuf, off, len);
                return;
            }

            int start = off;
            int end = off + len;
            for (int i = off; i < end; i++) {
                if (cbuf[i] == '>' && isPrecededByCDATAEndBrackets(i - off, i > off ? cbuf[i - 1] : NO_CHAR, i > off + 1 ? cbuf[i - 2] : NO_CHAR)) {
                    out.write(cbuf, start, i - start);
                    out.write(SPLIT_CDATA_END);
                    start = i;
                }
            }
            out.write(cbuf, start, end - start);
            updateTrailingBrackets(len, len > 0 ? cbuf[end - 1] : NO_CHAR, len > 1 ? cbuf[end - 2] : NO_CHAR);
        }

        @Override
        public void write(String str, int off, int len) throws IOException {
            if (!inSection) {
                out.write(str, off, len);
                return;
            }

            int start = off;
            int end = off + len;
            for (int i = str.indexOf('>', off); i >= 0 && i < end; i = str.indexOf('>', i + 1)) {
                if (isPrecededByCDATAEndBrackets(i - off, i > off ? str.charAt(i - 1) : NO_CHAR, i > off + 1 ? str.charAt(i - 2) : NO_CHAR)) {
                    out.write(str, start, i - start);
                    out.write(SPLIT_CDATA_END);
                    start = i;
                }
            }
            out.write(str, start, end - start);
            updateTrailingBrackets(len, len > 0 ? str.charAt(end - 1) : NO_CHAR, len > 1 ? str.charAt(end - 2) : NO_CHAR);
        }

        /**
         * @param charsBefore number of chars of the current write call before the '>'.
         * @param previous the char right before the '>', if within the current write call.
         * @param beforePrevious the char two positions before the '>', if within the current write call.
         */
        private boolean isPrecededByCDATAEndBrackets(int charsBefore, char previous, char beforePrevious) {
            if (charsBefore >= CDATA_END_BRACKETS) {
                return previous == ']' && beforePrevious == ']';
            }
            if (charsBefore == 1) {
                return previous == ']' && trailingBrackets >= 1;
            }
            return trailingBrackets == CDATA_END_BRACKETS;
        }

        private void updateTrailingBrackets(int length, char last, char beforeLast) {
            if (length == 0) {
                return;
            }
            if (last != ']') {
                trailingBrackets = 0;
            } else if (length == 1) {
                trailingBrackets = Math.min(trailingBrackets + 1, CDATA_END_BRACKETS);
            } else {
                trailingBrackets = beforeLast == ']' ? CDATA_END_BRACKETS : 1;
            }
        }

        @Override
        public void flush() throws IOException {
            out.flush();
        }

        @Override
        public void close() throws IOException {
            out.close();
        }
    }
}
