/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  The ASF licenses this file to You
 * under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.  For additional information regarding
 * copyright in this work, please see the NOTICE file in the top level
 * directory of this distribution.
 */

package org.apache.roller.weblogger.ui.rendering.servlets;

import java.io.IOException;
import java.io.InputStream;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.WebloggerException;
import org.apache.roller.weblogger.business.MediaFileManager;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.MediaFile;
import org.apache.roller.weblogger.pojos.Theme;
import org.apache.roller.weblogger.pojos.ThemeResource;
import org.apache.roller.weblogger.pojos.WeblogTheme;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.ui.rendering.util.ModDateHeaderUtil;
import org.apache.roller.weblogger.ui.rendering.util.WeblogPreviewResourceRequest;

/**
 * Special previewing servlet which serves files uploaded by users as well as
 * static resources in shared themes. This servlet differs from the normal
 * ResourceServlet because it can accept urls parameters which affect how it
 * behaves which are used for previewing.
 */
public class PreviewResourceServlet extends HttpServlet {

    private static final Log log = LogFactory.getLog(PreviewResourceServlet.class);

    private ServletContext context = null;

    @Override
    public void init(ServletConfig config) throws ServletException {
        super.init(config);
        log.info("Initializing PreviewResourceServlet");
        this.context = config.getServletContext();
    }

    /**
     * Handles requests for user uploaded resources.
     */
    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        WeblogPreviewResourceRequest resourceRequest;
        try {
            resourceRequest = new WeblogPreviewResourceRequest(request);
        } catch (Exception e) {
            log.debug("error creating weblog resource request", e);
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        Weblog weblog = getWeblog(resourceRequest);
        if (weblog == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        log.debug("Resource requested [" + resourceRequest.getResourcePath() + "]");

        Resource resource = getResource(resourceRequest, weblog);
        if (resource == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (ModDateHeaderUtil.respondIfNotModified(request, response, resource.getLastModified(), resourceRequest.getDeviceType())) {
            return;
        } else {
            ModDateHeaderUtil.setLastModifiedHeader(response, resource.getLastModified(), resourceRequest.getDeviceType());
        }

        response.setContentType(this.context.getMimeType(resourceRequest.getResourcePath()));

        try {
            resource.getInputStream().transferTo(response.getOutputStream());
        } catch (IOException ex) {
            log.error("Error writing resource file", ex);
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }
    }

    private Weblog getWeblog(WeblogPreviewResourceRequest resourceRequest) {
        try {
            return resourceRequest.getWeblog();
        } catch (Exception e) {
            log.debug("error getting weblog", e);
            return null;
        }
    }

    private Resource getResource(WeblogPreviewResourceRequest resourceRequest, Weblog weblog) {
        Resource resource = getThemeResource(resourceRequest, weblog);
        if (resource != null) {
            return resource;
        }

        resource = getSharedThemeResource(resourceRequest, weblog);
        if (resource != null) {
            return resource;
        }

        return getUploadedResource(resourceRequest, weblog);
    }

    private Resource getThemeResource(WeblogPreviewResourceRequest resourceRequest, Weblog weblog) {
        if (StringUtils.isEmpty(resourceRequest.getThemeName())) {
            return null;
        }

        Theme theme = resourceRequest.getTheme();
        ThemeResource themeResource = theme.getResource(resourceRequest.getResourcePath());
        if (themeResource == null) {
            return null;
        }

        return new Resource(themeResource.getLastModified(), themeResource.getInputStream());
    }

    private Resource getSharedThemeResource(WeblogPreviewResourceRequest resourceRequest, Weblog weblog) {
        try {
            WeblogTheme weblogTheme = weblog.getTheme();
            if (weblogTheme == null) {
                return null;
            }

            ThemeResource themeResource = weblogTheme.getResource(resourceRequest.getResourcePath());
            if (themeResource == null) {
                return null;
            }

            return new Resource(themeResource.getLastModified(), themeResource.getInputStream());
        } catch (Exception ex) {
            log.error("Error getting shared theme resource", ex);
            return null;
        }
    }

    private Resource getUploadedResource(WeblogPreviewResourceRequest resourceRequest, Weblog weblog) {
        try {
            MediaFileManager mmgr = WebloggerFactory.getWeblogger().getMediaFileManager();
            MediaFile mf = mmgr.getMediaFileByOriginalPath(weblog, resourceRequest.getResourcePath());
            return new Resource(mf.getLastModified(), mf.getInputStream());
        } catch (Exception ex) {
            log.debug("Unable to get uploaded resource", ex);
            return null;
        }
    }

    private static class Resource {
        private long lastModified;
        private InputStream inputStream;

        public Resource(long lastModified, InputStream inputStream) {
            this.lastModified = lastModified;
            this.inputStream = inputStream;
        }

        public long getLastModified() {
            return lastModified;
        }

        public InputStream getInputStream() {
            return inputStream;
        }
    }
}