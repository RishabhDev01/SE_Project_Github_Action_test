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

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.WebloggerException;
import org.apache.roller.weblogger.business.MediaFileManager;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.MediaFile;
import org.apache.roller.weblogger.pojos.ThemeResource;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.pojos.WeblogTheme;
import org.apache.roller.weblogger.ui.rendering.util.ModDateHeaderUtil;
import org.apache.roller.weblogger.ui.rendering.util.WeblogResourceRequest;

/**
 * Serves fixed-path files such as old-style uploads and theme resources, which
 * must exist at a fixed-path even if moved in media file folders.
 */
public class ResourceServlet extends HttpServlet {

    private static final long serialVersionUID = 1350679411381917714L;

    private static final Log log = LogFactory.getLog(ResourceServlet.class);

    private ServletContext context = null;

    @Override
    public void init(ServletConfig config) throws ServletException {

        super.init(config);

        log.info("Initializing ResourceServlet");

        this.context = config.getServletContext();
    }

    /**
     * Handles requests for user uploaded resources.
     */
    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        try {
            WeblogResourceRequest resourceRequest = parseRequest(request);
            Weblog weblog = resourceRequest.getWeblog();

            if (weblog == null) {
                throw new WebloggerException("unable to lookup weblog: "
                        + resourceRequest.getWeblogHandle());
            }

            serveResource(request, response, resourceRequest, weblog);

        } catch (Exception e) {
            handleRequestError(request, response, e);
        }
    }

    private WeblogResourceRequest parseRequest(HttpServletRequest request) throws Exception {
        WeblogResourceRequest resourceRequest = new WeblogResourceRequest(request);
        log.debug("Resource requested [" + resourceRequest.getResourcePath() + "]");
        return resourceRequest;
    }

    private void serveResource(HttpServletRequest request, HttpServletResponse response, WeblogResourceRequest resourceRequest, Weblog weblog)
            throws ServletException, IOException {

        long resourceLastMod = 0;
        InputStream resourceStream = null;

        try {
            resourceStream = getResourceStreamFromTheme(weblog, resourceRequest);
            if (resourceStream != null) {
                resourceLastMod = getResourceLastModifiedFromTheme(weblog, resourceRequest);
            }
        } catch (Exception ex) {
            handleThemeError(request, response, ex);
            return;
        }

        if (resourceStream == null) {
            try {
                resourceStream = getResourceStreamFromUploadDir(weblog, resourceRequest);
                if (resourceStream != null) {
                    resourceLastMod = getResourceLastModifiedFromUploadDir(weblog, resourceRequest);
                }
            } catch (Exception ex) {
                handleUploadDirError(request, response, ex);
                return;
            }
        }

        if (resourceStream == null) {
            handleResourceNotFoundError(request, response);
            return;
        }

        if (ModDateHeaderUtil.respondIfNotModified(request, response, resourceLastMod, resourceRequest.getDeviceType())) {
            return;
        } else {
            ModDateHeaderUtil.setLastModifiedHeader(response, resourceLastMod, resourceRequest.getDeviceType());
        }

        response.setContentType(this.context.getMimeType(resourceRequest.getResourcePath()));

        try {
            resourceStream.transferTo(response.getOutputStream());
        } catch (IOException ex) {
            handleResourceTransferError(request, response, ex);
        } finally {
            resourceStream.close();
        }
    }

    private InputStream getResourceStreamFromTheme(Weblog weblog, WeblogResourceRequest resourceRequest) throws Exception {
        WeblogTheme weblogTheme = weblog.getTheme();
        if (weblogTheme != null) {
            ThemeResource resource = weblogTheme.getResource(resourceRequest.getResourcePath());
            if (resource != null) {
                return resource.getInputStream();
            }
        }
        return null;
    }

    private long getResourceLastModifiedFromTheme(Weblog weblog, WeblogResourceRequest resourceRequest) throws Exception {
        WeblogTheme weblogTheme = weblog.getTheme();
        if (weblogTheme != null) {
            ThemeResource resource = weblogTheme.getResource(resourceRequest.getResourcePath());
            if (resource != null) {
                return resource.getLastModified();
            }
        }
        return 0;
    }

    private InputStream getResourceStreamFromUploadDir(Weblog weblog, WeblogResourceRequest resourceRequest) throws Exception {
        MediaFileManager mmgr = WebloggerFactory.getWeblogger().getMediaFileManager();
        MediaFile mf = mmgr.getMediaFileByOriginalPath(weblog, resourceRequest.getResourcePath());
        if (mf != null) {
            return mf.getInputStream();
        }
        return null;
    }

    private long getResourceLastModifiedFromUploadDir(Weblog weblog, WeblogResourceRequest resourceRequest) throws Exception {
        MediaFileManager mmgr = WebloggerFactory.getWeblogger().getMediaFileManager();
        MediaFile mf = mmgr.getMediaFileByOriginalPath(weblog, resourceRequest.getResourcePath());
        if (mf != null) {
            return mf.getLastModified();
        }
        return 0;
    }

    private void handleRequestError(HttpServletRequest request, HttpServletResponse response, Exception e) throws ServletException, IOException {
        if (!response.isCommitted()) {
            response.reset();
        }
        log.debug("error creating weblog resource request", e);
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private void handleThemeError(HttpServletRequest request, HttpServletResponse response, Exception ex) throws ServletException, IOException {
        if (!response.isCommitted()) {
            response.reset();
        }
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }

    private void handleUploadDirError(HttpServletRequest request, HttpServletResponse response, Exception ex) throws ServletException, IOException {
        if (!response.isCommitted()) {
            response.reset();
        }
        log.debug("Unable to get resource", ex);
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private void handleResourceNotFoundError(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        if (!response.isCommitted()) {
            response.reset();
        }
        log.debug("Resource not found");
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    private void handleResourceTransferError(HttpServletRequest request, HttpServletResponse response, IOException ex) throws ServletException, IOException {
        if (!response.isCommitted()) {
            response.reset();
        }
        response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
    }
}