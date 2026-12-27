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

package org.glassfish.mojarra.facelets.tag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;

import jakarta.faces.application.ProjectStage;
import jakarta.faces.component.html.HtmlOutputText;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.Location;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.MetaRule;
import jakarta.faces.view.facelets.Metadata;
import jakarta.faces.view.facelets.MetadataTarget;
import jakarta.faces.view.facelets.Tag;
import jakarta.faces.view.facelets.TagAttribute;

import org.glassfish.mojarra.util.FacesLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The <code>class</code> attribute of a tag is an alias of <code>styleClass</code>, and takes precedence when both are specified.
 */
class MetaRulesetImplTest {

    private static final String HTML = "jakarta.faces.html";

    private final Logger logger = FacesLogger.FACELETS_META.getLogger();
    private final List<String> warnings = new ArrayList<>();
    private final Handler warningCollector = new Handler() {

        @Override
        public void publish(LogRecord record) {
            warnings.add(record.getMessage());
        }

        @Override
        public void flush() {
            // Nothing is buffered.
        }

        @Override
        public void close() {
            // Nothing to release.
        }

    };

    @BeforeEach
    void collectWarnings() {
        logger.addHandler(warningCollector);
    }

    @AfterEach
    void releaseContextAndLogger() {
        logger.removeHandler(warningCollector);
        CurrentFacesContext.set(null);
    }

    @Test
    void classIsAppliedAsStyleClass() {
        assertEquals(Map.of("styleClass", "class value"), appliedAttributes("class"));
    }

    @Test
    void classTakesPrecedenceOverStyleClassInAnyOrder() {
        assertEquals(Map.of("styleClass", "class value"), appliedAttributes("class", "styleClass"));
        assertEquals(Map.of("styleClass", "class value"), appliedAttributes("styleClass", "class"));
    }

    @Test
    void specifyingBothIsWarnedAboutInDevelopment() {
        setProjectStage(ProjectStage.Development);
        appliedAttributes("class", "styleClass");
        appliedAttributes("styleClass", "class");

        assertEquals(2, warnings.size());
        assertTrue(warnings.get(0).contains("test.xhtml"), warnings.get(0));
        assertEquals(warnings.get(0), warnings.get(1));
    }

    @Test
    void specifyingBothIsNotWarnedAboutInProduction() {
        setProjectStage(ProjectStage.Production);
        appliedAttributes("class", "styleClass");

        assertEquals(List.of(), warnings);
    }

    @Test
    void specifyingOneIsNotWarnedAbout() {
        setProjectStage(ProjectStage.Development);
        appliedAttributes("class", "title");
        appliedAttributes("styleClass", "title");

        assertEquals(List.of(), warnings);
    }

    private static Map<String, String> appliedAttributes(String... names) {
        TagAttribute[] attributes = Stream.of(names).map(MetaRulesetImplTest::attribute).toArray(TagAttribute[]::new);
        Tag tag = new Tag(location(), HTML, "outputText", "h:outputText", new TagAttributesImpl(attributes));
        Map<String, String> applied = new HashMap<>();

        new MetaRulesetImpl(tag, HtmlOutputText.class).addRule(new MetaRule() {

            @Override
            public Metadata applyRule(String name, TagAttribute attribute, MetadataTarget meta) {
                applied.put(name, attribute.getValue());
                return new Metadata() {

                    @Override
                    public void applyMetadata(FaceletContext ctx, Object instance) {
                        // Only the name which the rule is given matters.
                    }

                };
            }

        }).finish();

        return applied;
    }

    private static TagAttribute attribute(String name) {
        return new TagAttributeImpl(location(), HTML, name, name, name + " value");
    }

    private static Location location() {
        return new Location("test.xhtml", 1, 1);
    }

    private static void setProjectStage(ProjectStage projectStage) {
        FacesContext context = mock(FacesContext.class);
        when(context.isProjectStage(projectStage)).thenReturn(true);
        CurrentFacesContext.set(context);
    }

    private abstract static class CurrentFacesContext extends FacesContext {

        static void set(FacesContext context) {
            setCurrentInstance(context);
        }

    }

}
