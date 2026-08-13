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
import java.util.Date;
import java.util.HashMap;

import javax.servlet.ServletConfig;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.util.RollerConstants;
import org.apache.roller.weblogger.config.WebloggerRuntimeConfig;
import org.apache.roller.planet.business.PlanetManager;
import org.apache.roller.planet.config.PlanetRuntimeConfig;
import org.apache.roller.planet.pojos.Planet;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.pojos.StaticTemplate;
import org.apache.roller.weblogger.pojos.Template;
import org.apache.roller.weblogger.pojos.TemplateRendition.TemplateLanguage;
import org.apache.roller.weblogger.ui.rendering.Renderer;
import org.apache.roller.weblogger.ui.rendering.RendererManager;
import org.apache.roller.weblogger.ui.rendering.mobile.MobileDeviceRepository.DeviceType;
import org.apache.roller.weblogger.ui.rendering.model.UtilitiesModel;
import org.apache.roller.weblogger.ui.rendering.util.cache.PlanetCache;
import org.apache.roller.weblogger.ui.rendering.util.PlanetRequest;
import org.apache.roller.weblogger.ui.rendering.util.ModDateHeaderUtil;
import org.apache.roller.weblogger.util.cache.CachedContent;

/**
 * Planet Roller RSS feed.
 */
public class PlanetFeedServlet extends HttpServlet {

    private static Log log = LogFactory.getLog(PlanetFeedServlet.class);
    private PlanetCache planetCache = null;

    /**
     * Init method for this servlet
     */
    @Override
    public void init(ServletConfig servletConfig) throws ServletException {

        super.init(servletConfig);

        log.info("Initializing PlanetRssServlet");

        this.planetCache = PlanetCache.getInstance();
    }

    /**
     * Handle GET requests for weblog pages.
     */
    @Override
    public void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {

        log.debug("Entering");

        PlanetRequest planetRequest = createPlanetRequest(request);
        if (planetRequest == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        if (handleNotModifiedResponse(request, response, planetRequest)) {
            return;
        }

        setContentType(request, response);

        HashMap<String, Object> model = createModel(request, planetRequest);

        Renderer renderer = getRenderer();
        if (renderer == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        CachedContent rendererOutput = renderContent(model, renderer);

        if (rendererOutput == null) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }

        writeResponse(response, rendererOutput);

        cacheContent(planetRequest, rendererOutput);
    }

    private PlanetRequest createPlanetRequest(HttpServletRequest request) {
        try {
            return new PlanetRequest(request);
        } catch (Exception e) {
            log.debug("error creating planet request", e);
            return null;
        }
    }

    private boolean handleNotModifiedResponse(HttpServletRequest request, HttpServletResponse response, PlanetRequest planetRequest) {
        Date lastModified = planetCache.getLastModified();
        return ModDateHeaderUtil.respondIfNotModified(request, response, lastModified.getTime(), planetRequest.getDeviceType());
    }

    private void setContentType(HttpServletRequest request, HttpServletResponse response) {
        String accepts = request.getHeader("Accept");
        String userAgent = request.getHeader("User-Agent");
        if (accepts != null && userAgent != null && accepts.contains("*/*") && userAgent.startsWith("Mozilla")) {
            response.setContentType("text/xml");
        } else {
            response.setContentType("application/rss+xml; charset=utf-8");
        }
    }

    private HashMap<String, Object> createModel(HttpServletRequest request, PlanetRequest planetRequest) {
        PlanetManager planet = WebloggerFactory.getWeblogger().getPlanetManager();
        HashMap<String, Object> model = new HashMap<>();

        try {
            if (request.getParameter("group") != null) {
                Planet planetObject = planet.getWeblogger("default");
                model.put("group", planet.getGroup(planetObject, request.getParameter("group")));
            }

            model.put("planet", planet);
            model.put("date", new Date());
            model.put("utils", new UtilitiesModel());
            model.put("lastModified", planetCache.getLastModified());

            model.put("siteName", PlanetRuntimeConfig.getProperty("planet.site.name"));
            model.put("siteDescription", PlanetRuntimeConfig.getProperty("planet.site.description"));

            if (StringUtils.isNotEmpty(WebloggerRuntimeConfig.getProperty("planet.site.absoluteurl"))) {
                model.put("absoluteSite", PlanetRuntimeConfig.getProperty("planet.site.absoluteurl"));
            } else {
                model.put("absoluteSite", WebloggerRuntimeConfig.getAbsoluteContextURL());
            }

            model.put("feedStyle", WebloggerRuntimeConfig.getBooleanProperty("site.newsfeeds.styledFeeds"));

            int numEntries = WebloggerRuntimeConfig.getIntProperty("site.newsfeeds.defaultEntries");
            int entryCount = getEntryCount(request, numEntries);
            model.put("entryCount", entryCount);
        } catch (Exception ex) {
            log.error("Error loading model objects for page", ex);
            throw new RuntimeException(ex);
        }

        return model;
    }

    private int getEntryCount(HttpServletRequest request, int numEntries) {
        int entryCount = numEntries;
        String sCount = request.getParameter("count");
        if (sCount != null) {
            try {
                entryCount = Integer.parseInt(sCount);
            } catch (NumberFormatException e) {
                log.warn("Improperly formatted count parameter");
            }
            if (entryCount > numEntries) {
                entryCount = numEntries;
            }
            if (entryCount < 0) {
                entryCount = 0;
            }
        }
        return entryCount;
    }

    private Renderer getRenderer() {
        try {
            Template template = new StaticTemplate("templates/planet/planetrss.vm", TemplateLanguage.VELOCITY);
            return RendererManager.getRenderer(template, DeviceType.mobile);
        } catch (Exception e) {
            log.error("Couldn't find renderer for planet rss", e);
            return null;
        }
    }

    private CachedContent renderContent(HashMap<String, Object> model, Renderer renderer) {
        CachedContent rendererOutput = new CachedContent(RollerConstants.TWENTYFOUR_KB_IN_BYTES);
        try {
            renderer.render(model, rendererOutput.getCachedWriter());
            rendererOutput.flush();
            rendererOutput.close();
        } catch (Exception e) {
            log.error("Error during rendering for planet rss", e);
            return null;
        }
        return rendererOutput;
    }

    private void writeResponse(HttpServletResponse response, CachedContent rendererOutput) {
        try {
            response.setContentLength(rendererOutput.getContent().length);
            response.getOutputStream().write(rendererOutput.getContent());
        } catch (Exception e) {
            log.error("Error writing response", e);
            throw new RuntimeException(e);
        }
    }

    private void cacheContent(PlanetRequest planetRequest, CachedContent rendererOutput) {
        String cacheKey = PlanetCache.CACHE_ID + ":" + generateKey(planetRequest);
        planetCache.put(cacheKey, rendererOutput);
    }

    /**
     * Generate a cache key from a parsed planet request. This generates a key
     * of the form ...
     * 
     * <context>/<type>/<language>[/user] or
     * <context>/<type>[/flavor]/<language>[/excerpts]
     * 
     * 
     * examples ...
     * 
     * planet/page/en planet/feed/rss/en/excerpts
     * 
     */
    private String generateKey(PlanetRequest planetRequest) {

        StringBuilder key = new StringBuilder();
        key.append(planetRequest.getContext());
        key.append("/");
        key.append(planetRequest.getType());

        if (planetRequest.getFlavor() != null) {
            key.append("/").append(planetRequest.getFlavor());
        }

        // add language
        key.append("/").append(planetRequest.getLanguage());

        if (planetRequest.getFlavor() != null) {
            // add excerpts
            if (planetRequest.isExcerpts()) {
                key.append("/excerpts");
            }
        } else {
            // add login state
            if (planetRequest.getAuthenticUser() != null) {
                key.append("/user=").append(planetRequest.getAuthenticUser());
            }
        }

        // add group
        if (planetRequest.getGroup() != null) {
            key.append("/group=").append(planetRequest.getGroup());
        }

        return key.toString();
    }
}