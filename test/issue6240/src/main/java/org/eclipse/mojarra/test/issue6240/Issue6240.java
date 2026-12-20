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

package org.eclipse.mojarra.test.issue6240;

import static java.util.stream.Collectors.toList;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.model.SelectItem;
import jakarta.inject.Named;

@Named
@RequestScoped
public class Issue6240 {

    public enum Color {
        RED, GREEN;

        public String getTitle() {
            return "Title of " + name();
        }
    }

    private Color fromMap;
    private Color fromEntry;
    private Color fromSelectItems;

    public Map<String, Color> getMap() {
        Map<String, Color> map = new LinkedHashMap<>();
        for (Color color : Color.values()) {
            map.put(color.name(), color);
        }
        return map;
    }

    public List<SelectItem> getSelectItems() {
        return Stream.of(Color.values()).map(color -> new SelectItem(color, "Label of " + color)).collect(toList());
    }

    public Color getFromMap() {
        return fromMap;
    }

    public void setFromMap(Color fromMap) {
        this.fromMap = fromMap;
    }

    public Color getFromEntry() {
        return fromEntry;
    }

    public void setFromEntry(Color fromEntry) {
        this.fromEntry = fromEntry;
    }

    public Color getFromSelectItems() {
        return fromSelectItems;
    }

    public void setFromSelectItems(Color fromSelectItems) {
        this.fromSelectItems = fromSelectItems;
    }
}
