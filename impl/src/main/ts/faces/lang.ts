///
/// Copyright (c) 2026 Contributors to the Eclipse Foundation.
///
/// This program and the accompanying materials are made available under the
/// terms of the Eclipse Public License v. 2.0, which is available at
/// http://www.eclipse.org/legal/epl-2.0.
///
/// This Source Code may also be made available under the following Secondary
/// Licenses when the conditions for such availability set forth in the
/// Eclipse Public License v. 2.0 are satisfied: GNU General Public License,
/// version 2 with the GNU Classpath Exception, which is available at
/// https://www.gnu.org/software/classpath/license.html.
///
/// SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0
///

/** Tiny JS-language helpers shared across the `faces` namespace modules. */

import { UDEF } from "./constants";

export const isNull = (value: unknown): boolean =>
    typeof value === UDEF || (typeof value === "object" && !value);

export const isNotNull = (value: unknown): boolean => !isNull(value);

/** True if a string contains a substring, or an array contains a value. */
export const contains = function(stringOrArray: string | unknown[], value: unknown): boolean {
    return (stringOrArray as string).indexOf(value as string) !== -1;
};

/** Escape the characters which have a special meaning in a regular expression. */
export const escapeRegExp = (string: string): string => string.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
