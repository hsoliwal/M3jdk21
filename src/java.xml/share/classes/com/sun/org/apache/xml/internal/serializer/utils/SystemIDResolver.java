/*
 * Copyright (c) 2022, Oracle and/or its affiliates. All rights reserved.
 */
/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.sun.org.apache.xml.internal.serializer.utils;

import javax.xml.transform.TransformerException;

import com.sun.org.apache.xml.internal.serializer.utils.URI.MalformedURIException;

/**
 * This class is used to resolve relative URIs and SystemID
 * strings into absolute URIs.
 *
 * <p>This is a generic utility for resolving URIs, other than the
 * fact that it's declared to throw TransformerException.  Please
 * see code comments for details on how resolution is performed.</p>
 *
 * Single-argument resolution uses the shared Xalan resolver. Relative URI
 * parsing retains the serializer URI type and its exceptions.
 *
 * This class is not a public API, it is only public because it is
 * used in com.sun.org.apache.xml.internal.serializer.
 *
 * @xsl.usage internal
 *
 * @LastModified: Jan 2022
 */
public final class SystemIDResolver
{

  /**
   * Get an absolute URI from a given relative URI (local path).
   *
   * <p>The relative URI is a local filesystem path. The path can be
   * absolute or relative. If it is a relative path, it is resolved relative
   * to the system property "user.dir" if it is available; if not (i.e. in an
   * Applet perhaps which throws SecurityException) then we just return the
   * relative path. The space and backslash characters are also replaced to
   * generate a good absolute URI.</p>
   *
   * @param localPath The relative URI to resolve
   *
   * @return Resolved absolute URI
   */
  public static String getAbsoluteURIFromRelative(String localPath)
  {
    return com.sun.org.apache.xml.internal.utils.SystemIDResolver.getAbsoluteURIFromRelative(localPath);
  }

  /**
   * Return true if the systemId denotes an absolute URI .
   *
   * @param systemId The systemId string
   * @return true if the systemId is an an absolute URI
   */
  public static boolean isAbsoluteURI(String systemId)
  {
    return com.sun.org.apache.xml.internal.utils.SystemIDResolver.isAbsoluteURI(systemId);
  }

  /**
   * Return true if the local path is an absolute path.
   *
   * @param systemId The path string
   * @return true if the path is absolute
   */
  public static boolean isAbsolutePath(String systemId)
  {
    return com.sun.org.apache.xml.internal.utils.SystemIDResolver.isAbsolutePath(systemId);
  }

  /**
   * Replace spaces with "%20" and backslashes with forward slashes in
   * the input string to generate a well-formed URI string.
   *
   * @param str The input string
   * @return The string after conversion
   */
  private static String replaceChars(String str)
  {
    int firstSpace = str.indexOf(' ');
    if (firstSpace < 0) {
      String normalized = str.replace('\\', '/');
      // StringBuffer.toString() historically returned a fresh nonempty string.
      if (normalized != str) {
        return normalized;
      }
      return str.isEmpty() ? "" : new String(str);
    }
    int spaces = 0;
    for (int i = firstSpace; i >= 0; i = str.indexOf(' ', i + 1)) {
      spaces++;
    }
    long length = (long) str.length() + 2L * spaces;
    StringBuilder result = new StringBuilder((int) Math.min(length, Integer.MAX_VALUE));
    for (int i = 0; i < str.length(); i++) {
      char c = str.charAt(i);
      if (c == ' ') {
        result.append("%20");
      } else {
        result.append(c == '\\' ? '/' : c);
      }
    }
    return result.toString();
  }

  /**
   * Take a SystemID string and try to turn it into a good absolute URI.
   *
   * @param systemId A URI string, which may be absolute or relative.
   *
   * @return The resolved absolute URI
   */
  public static String getAbsoluteURI(String systemId)
  {
    return com.sun.org.apache.xml.internal.utils.SystemIDResolver.getAbsoluteURI(systemId);
  }


  /**
   * Take a SystemID string and try to turn it into a good absolute URI.
   *
   * @param urlString SystemID string
   * @param base The URI string used as the base for resolving the systemID
   *
   * @return The resolved absolute URI
   * @throws TransformerException thrown if the string can't be turned into a URI.
   */
  public static String getAbsoluteURI(String urlString, String base)
          throws TransformerException
  {
    if (base == null || base.length() == 0)
      return getAbsoluteURI(urlString);

    String absoluteBase = getAbsoluteURI(base);
    URI uri = null;
    try
    {
      URI baseURI = new URI(absoluteBase);
      uri = new URI(baseURI, urlString);
    }
    catch (MalformedURIException mue)
    {
      throw new TransformerException(mue);
    }

    return replaceChars(uri.toString());
  }

}
