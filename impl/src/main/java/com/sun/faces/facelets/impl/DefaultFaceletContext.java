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

package com.sun.faces.facelets.impl;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.sun.faces.facelets.FaceletContextImplBase;
import com.sun.faces.facelets.TemplateClient;
import com.sun.faces.facelets.el.DefaultVariableMapper;

import jakarta.el.ELContext;
import jakarta.el.ELException;
import jakarta.el.ELResolver;
import jakarta.el.ExpressionFactory;
import jakarta.el.FunctionMapper;
import jakarta.el.ValueExpression;
import jakarta.el.VariableMapper;
import jakarta.faces.FacesException;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.facelets.Facelet;
import jakarta.faces.view.facelets.FaceletContext;

/**
 * Default FaceletContext implementation.
 *
 * A single FaceletContext is used for all Facelets involved in an invocation of
 * {@link com.sun.faces.facelets.Facelet#apply(FacesContext, UIComponent) Facelet#apply(FacesContext, UIComponent)}.
 *
 * @author Jacob Hookom
 * @version $Id: DefaultFaceletContext.java,v 1.4.4.3 2006/03/25 01:01:53 jhook Exp $
 */
final class DefaultFaceletContext extends FaceletContextImplBase {

    /** Stands in for {@link #localIds} once resolved, for a Facelet that caches no first ids for this context. */
    private static final String[] NOT_CACHED = new String[0];

    private final FacesContext faces;

    private final ELContext ctx;

    private final DefaultFacelet facelet;
    private final List<Facelet> faceletHierarchy;

    private VariableMapper varMapper;

    private FunctionMapper fnMapper;

    private final Map<String, Integer> ids;
    /**
     * Per-tag unique-id counters for this build, one {@link SlotCounters} per Facelet, whose counts are indexed by the
     * slot a tag handler reserved through {@link DefaultFacelet#getIdSlot(String)}. Shared across the whole context chain (like
     * {@link #ids}) so a Facelet included twice in one build keeps counting where the first inclusion left off.
     */
    private final Map<DefaultFacelet, SlotCounters> idCounters;
    /** {@link #facelet}'s entry in {@link #idCounters}, resolved on first use. See {@link #localCounters()}. */
    private SlotCounters localCounters;
    /**
     * {@link #facelet}'s first ids for the prefix this context generates under, resolved on first use, or
     * {@link #NOT_CACHED} once resolved to a Facelet holding none for that prefix. See {@link #localIds(String)}.
     */
    private String[] localIds;
    private final Map<Integer, Integer> prefixes;
    /**
     * Counts, per row of an iteration, the ids of the tags it applies and the prefixes of the contexts it creates, shared
     * across the whole context chain. A tag which decides at build time what it applies counts as an iteration of one
     * row.
     */
    private final IterationIds iterationIds;
    private String prefix;
    /**
     * The {@link IterationIds#currentRow() row} {@link #prefix} was counted in. The prefix tells this context apart
     * within that row, so an id this context generates in that row carries no count or path of its own.
     */
    private long prefixRow = IterationIds.NO_ROW_ID;
    /**
     * Whether {@link #prefixRow} and the rows enclosing it are all first rows, whose ids are worth caching: they belong
     * to the structure of the view, where every later row belongs to the data it iterates.
     */
    private boolean prefixInFirstRows;
    private final StringBuilder uniqueIdBuilder = new StringBuilder(30);
    /**
     * The {@link IdMapper} in effect for this build, or {@code null} when ids are not aliased. {@link DefaultFacelet}
     * installs the outermost Facelet's mapper before it constructs the outermost context and removes it only once the
     * whole build is done, so it does not change while any context in the chain is alive.
     */
    private final IdMapper idMapper;

    public DefaultFaceletContext(DefaultFaceletContext ctx, DefaultFacelet facelet) {
        this.ctx = ctx.ctx;
        clients = ctx.clients;
        faces = ctx.faces;
        fnMapper = ctx.fnMapper;
        ids = ctx.ids;
        idCounters = ctx.idCounters;
        prefixes = ctx.prefixes;
        iterationIds = ctx.iterationIds;
        varMapper = ctx.varMapper;
        faceletHierarchy = new ArrayList<>(ctx.faceletHierarchy.size() + 1);
        faceletHierarchy.addAll(ctx.faceletHierarchy);
        faceletHierarchy.add(facelet);
        this.facelet = facelet;
        idMapper = ctx.idMapper;
        Integer hash = hierarchyHash();
        if (iterationIds.isIterating()) {
            prefix = iterationPrefix(hash);
            prefixRow = iterationIds.currentRow();
            prefixInFirstRows = iterationIds.isInFirstRows();
        } else {
            prefix = plainPrefix(hash);
        }
        faces.getAttributes().put(FaceletContext.FACELET_CONTEXT_KEY, this);
    }

    public DefaultFaceletContext(FacesContext faces, DefaultFacelet facelet) {
        ctx = faces.getELContext();
        ids = new HashMap<>();
        idCounters = new IdentityHashMap<>();
        prefixes = new HashMap<>();
        iterationIds = new IterationIds();
        clients = new ArrayList<>(5);
        this.faces = faces;
        faceletHierarchy = new ArrayList<>(1);
        faceletHierarchy.add(facelet);
        this.facelet = facelet;
        varMapper = ctx.getVariableMapper();
        if (varMapper == null) {
            varMapper = new DefaultVariableMapper();
        }
        fnMapper = ctx.getFunctionMapper();
        idMapper = IdMapper.getMapper(faces);
        this.faces.getAttributes().put(FaceletContext.FACELET_CONTEXT_KEY, this);
    }

    @Override
    public String getAliasedId(String id) {
        return idMapper != null ? idMapper.getAliasedId(id) : id;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#getFacesContext()
     */
    @Override
    public FacesContext getFacesContext() {
        return faces;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#getExpressionFactory()
     */
    @Override
    public ExpressionFactory getExpressionFactory() {
        return facelet.getExpressionFactory();
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#setVariableMapper(jakarta.el.VariableMapper)
     */
    @Override
    public void setVariableMapper(VariableMapper varMapper) {
        // Assert.param("varMapper", varMapper);
        this.varMapper = varMapper;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#setFunctionMapper(jakarta.el.FunctionMapper)
     */
    @Override
    public void setFunctionMapper(FunctionMapper fnMapper) {
        // Assert.param("fnMapper", fnMapper);
        this.fnMapper = fnMapper;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#includeFacelet(jakarta.faces.component.UIComponent, java.lang.String)
     */
    @Override
    public void includeFacelet(UIComponent parent, String relativePath) throws IOException, FacesException, ELException {
        facelet.include(this, parent, relativePath);
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.el.ELContext#getFunctionMapper()
     */
    @Override
    public FunctionMapper getFunctionMapper() {
        return fnMapper;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.el.ELContext#getVariableMapper()
     */
    @Override
    public VariableMapper getVariableMapper() {
        return varMapper;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.el.ELContext#getContext(java.lang.Class)
     */
    @Override
    public Object getContext(Class key) {
        return ctx.getContext(key);
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.el.ELContext#putContext(java.lang.Class, java.lang.Object)
     */
    @Override
    public void putContext(Class key, Object contextObject) {
        ctx.putContext(key, contextObject);
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#generateUniqueId(java.lang.String)
     */
    @Override
    public String generateUniqueId(String base) {

        ensurePrefix();

        if (iterationIds.isIterating()) {
            int count = iterationIds.count(base);
            int repeat = iterationIds.repeat();
            if (isPrefixRow()) {
                return buildUniqueId(base, 0, "", repeat);
            }
            return buildUniqueId(base, count, iterationIds.path(), repeat);
        }

        Integer cnt = ids.get(base);
        if (cnt == null) {
            ids.put(base, 0);
            return buildUniqueId(base, 0);
        } else {
            int i = cnt.intValue() + 1;
            ids.put(base, i);
            return buildUniqueId(base, i);
        }
    }

    @Override
    public Facelet getUniqueIdSlotOwner() {
        return facelet;
    }

    @Override
    public int getUniqueIdSlot(String tagId) {
        return facelet.getIdSlot(tagId);
    }

    /**
     * Slot-based counterpart of {@link #generateUniqueId(String)}: same id, but the counter for {@code base} is read
     * from {@code owner}'s counter array at {@code slot} rather than looked up by tag id in a map. A tag handler
     * reserves its slot once and reuses it for every build, which is what keeps the per-component build cost of a
     * view free of map inserts.
     *
     * @param base the tag id, as passed to {@link #generateUniqueId(String)}
     * @param owner the Facelet the slot was reserved from
     * @param slot the reserved slot
     * @return the generated unique id
     */
    @Override
    public String generateUniqueId(String base, Facelet owner, int slot) {

        String prefix = ensurePrefix();

        boolean local = owner == facelet;
        SlotCounters slotCounters = local ? localCounters() : counters((DefaultFacelet) owner);
        int[] counts = slotCounters.counts(slot, ((DefaultFacelet) owner).getIdSlotCount());

        int count;
        String path = "";
        int repeat = 0;
        boolean inFirstRows = true;

        if (iterationIds.isIterating()) {
            int rowCount = iterationIds.count((DefaultFacelet) owner, counts.length, slot);
            repeat = iterationIds.repeat();
            if (isPrefixRow()) {
                count = 0;
                inFirstRows = prefixInFirstRows;
            } else {
                count = rowCount;
                path = iterationIds.path();
                inFirstRows = iterationIds.isInFirstRows();
            }
        } else {
            count = counts[slot]++;
        }

        // Only a tag's first id within a build is worth caching, only in first rows, and only for the Facelet this
        // context applies, whose ids this context holds on a field. Anything else is built.
        if (count > 0 || repeat > 0 || !local || !inFirstRows) {
            return buildUniqueId(base, count, path, repeat);
        }

        return firstUniqueId(base, slot, prefix, path);
    }

    /**
     * Returns the id {@code base} generates the first time it is applied under {@code prefix} in the iteration of
     * {@code path}, from the Facelet being applied when it caches one for that path, and by building and caching it
     * otherwise. The prefix must be settled, as it selects the cache entry.
     */
    private String firstUniqueId(String base, int slot, String prefix, String path) {
        String[] ids = localIds(prefix);

        if (ids == NOT_CACHED) {
            return buildUniqueId(base, 0, path, 0);
        }

        if (slot >= ids.length) {
            ids = facelet.growFirstIds(prefix, ids);
            localIds = ids;
        }

        String id = ids[slot];

        if (id == null || !isFirstUniqueId(id, prefix, base, path)) {
            id = buildUniqueId(base, 0, path, 0);
            ids[slot] = id;
        }

        return id;
    }

    /**
     * Whether {@code id}, cached for {@code base} under {@code prefix}, is the one built for {@code path}. A first id
     * is {@code prefix_base} followed by the path it was built for, so its length and its end tell its path, and
     * checking one string keeps the check atomic under concurrent builds sharing the cache.
     */
    private static boolean isFirstUniqueId(String id, String prefix, String base, String path) {
        return id.length() == prefix.length() + 1 + base.length() + path.length() && id.endsWith(path);
    }

    /**
     * Returns the Facelet being applied's first ids for {@code prefix}, holding onto them so that the common case -- a
     * tag generating its first id in its own Facelet -- costs an array index per component.
     */
    private String[] localIds(String prefix) {
        if (localIds == null) {
            String[] ids = facelet.firstIds(prefix);
            localIds = ids == null ? NOT_CACHED : ids;
        }
        return localIds;
    }

    /**
     * Returns the {@link SlotCounters} of the Facelet this context is applying, holding onto them so that the common
     * case -- a tag counting ids in its own Facelet -- costs an array index per component.
     */
    private SlotCounters localCounters() {
        if (localCounters == null) {
            localCounters = counters(facelet);
        }
        return localCounters;
    }

    private SlotCounters counters(DefaultFacelet owner) {
        return idCounters.computeIfAbsent(owner, f -> new SlotCounters(f.getIdSlotCount()));
    }

    /**
     * The per-slot counters of one Facelet in one build, held once for every context of the build which applies that
     * Facelet, so that a context which grows them grows them for every other one too.
     */
    private static final class SlotCounters {

        private int[] counts;

        private SlotCounters(int slotCount) {
            counts = new int[slotCount];
        }

        /**
         * Returns the counts, first resized to the given slot count when they do not cover {@code slot} -- a Facelet
         * applied for the first time reserves its slots as its tags are first applied.
         */
        private int[] counts(int slot, int slotCount) {
            if (slot >= counts.length) {
                counts = Arrays.copyOf(counts, slotCount);
            }
            return counts;
        }
    }

    /**
     * Settles this context's id prefix if it has not been settled yet.
     *
     * @return the prefix every id this context generates carries
     */
    private String ensurePrefix() {
        if (prefix == null) {
            prefix = plainPrefix(hierarchyHash());
        }

        return prefix;
    }

    /**
     * The prefix of a context created outside an iteration, counted per application of its Facelet hierarchy.
     */
    private String plainPrefix(Integer hash) {
        Integer last = prefixes.get(hash);
        int count = last == null ? 0 : last + 1;
        prefixes.put(hash, count);
        return prefix(hash, count, "", 0);
    }

    private boolean isPrefixRow() {
        return prefixRow == iterationIds.currentRow();
    }

    @Override
    public String iterationKey(String tagId) {
        return iterationIds.key(tagId);
    }

    @Override
    public void startIteration(String key) {
        iterationIds.start(key);
    }

    @Override
    public void startIterationRow(int row) {
        iterationIds.row(row);
    }

    @Override
    public void stopIteration() {
        iterationIds.stop();
    }

    /**
     * The hash of the aliases of the Facelets this context applies, which the prefix of its ids is counted by.
     */
    private Integer hierarchyHash() {
        StringBuilder builder = new StringBuilder(faceletHierarchy.size() * 30);
        for (int i = 0; i < faceletHierarchy.size(); i++) {
            DefaultFacelet facelet = (DefaultFacelet) faceletHierarchy.get(i);
            builder.append(facelet.getAlias());
        }
        return builder.toString().hashCode();
    }

    /**
     * The prefix of a context created inside an iteration, counted per row of the iteration when the context is
     * created, so that it does not depend on where in the applied Facelet the first id is generated.
     */
    private String iterationPrefix(Integer hash) {
        int count = iterationIds.countPrefix(hash);
        return prefix(hash, count, iterationIds.path(), iterationIds.repeat());
    }

    private static String prefix(Integer hash, int count, String path, int repeat) {
        StringBuilder builder = new StringBuilder();
        builder.append(hash);
        appendIterationSuffix(builder, count, path, repeat);
        return builder.toString();
    }

    private String buildUniqueId(String base, int count) {
        return buildUniqueId(base, count, "", 0);
    }

    private String buildUniqueId(String base, int count, String path, int repeat) {
        uniqueIdBuilder.delete(0, uniqueIdBuilder.length());
        uniqueIdBuilder.append(prefix);
        uniqueIdBuilder.append("_");
        uniqueIdBuilder.append(base);
        appendIterationSuffix(uniqueIdBuilder, count, path, repeat);
        return uniqueIdBuilder.toString();
    }

    /**
     * Appends {@code [_count][path][-repeat]}, the part of an id or prefix which tells its applications apart.
     */
    private static void appendIterationSuffix(StringBuilder builder, int count, String path, int repeat) {
        if (count > 0) {
            builder.append('_');
            builder.append(count);
        }
        builder.append(path);
        if (repeat > 0) {
            builder.append('-');
            builder.append(repeat);
        }
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#getAttribute(java.lang.String)
     */
    @Override
    public Object getAttribute(String name) {
        if (varMapper != null) {
            ValueExpression ve = varMapper.resolveVariable(name);
            if (ve != null) {
                return ve.getValue(this);
            }
        }
        return null;
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#setAttribute(java.lang.String, java.lang.Object)
     */
    @Override
    public void setAttribute(String name, Object value) {
        if (varMapper != null) {
            if (value == null) {
                varMapper.setVariable(name, null);
            } else {
                varMapper.setVariable(name, facelet.getExpressionFactory().createValueExpression(value, Object.class));
            }
        }
    }

    /*
     * (non-Javadoc)
     *
     * @see jakarta.faces.view.facelets.FaceletContext#includeFacelet(jakarta.faces.component.UIComponent, java.net.URL)
     */
    @Override
    public void includeFacelet(UIComponent parent, URL absolutePath) throws IOException, FacesException, ELException {
        facelet.include(this, parent, absolutePath);
    }

    @Override
    public ELResolver getELResolver() {
        return ctx.getELResolver();
    }

    private final List<TemplateManager> clients;

    @Override
    public void popClient(TemplateClient client) {
        if (!clients.isEmpty()) {
            Iterator itr = clients.iterator();
            while (itr.hasNext()) {
                if (itr.next().equals(client)) {
                    itr.remove();
                    return;
                }
            }
        }
        throw new IllegalStateException(client + " not found");
    }

    @Override
    public void pushClient(final TemplateClient client) {
        clients.add(0, new TemplateManager(facelet, client, true));
    }

    @Override
    public void extendClient(final TemplateClient client) {
        clients.add(new TemplateManager(facelet, client, false));
    }

    @Override
    public boolean includeDefinition(UIComponent parent, String name) throws IOException {
        boolean found = false;
        TemplateManager client;

        for (int i = 0, size = clients.size(); i < size && !found; i++) {
            client = clients.get(i);
            // noinspection EqualsBetweenInconvertibleTypes
            if (client.equals(facelet)) {
                continue;
            }
            found = client.apply(this, parent, name);
        }

        return found;
    }

    private final static class TemplateManager implements TemplateClient {
        private final DefaultFacelet owner;

        private final TemplateClient target;

        private final boolean root;

        private final Set<String> names = new HashSet<>();

        public TemplateManager(DefaultFacelet owner, TemplateClient target, boolean root) {
            this.owner = owner;
            this.target = target;
            this.root = root;
        }

        @Override
        public boolean apply(FaceletContext ctx, UIComponent parent, String name) throws IOException {

            String testName = name != null ? name : "facelets._NULL_DEF_";
            if (names.contains(testName)) {
                return false;
            } else {
                names.add(testName);
                boolean found = target.apply(new DefaultFaceletContext((DefaultFaceletContext) ctx, owner), parent, name);
                names.remove(testName);
                return found;
            }
        }

        @Override
        public boolean equals(Object o) {
            // System.out.println(this.owner.getAlias() + " == " +
            // ((DefaultFacelet) o).getAlias());
            return owner == o || target == o;
        }

        public boolean isRoot() {
            return root;
        }
    }

    @Override
    public boolean isPropertyResolved() {
        return ctx.isPropertyResolved();
    }

    @Override
    public void setPropertyResolved(boolean resolved) {
        ctx.setPropertyResolved(resolved);
    }
}
