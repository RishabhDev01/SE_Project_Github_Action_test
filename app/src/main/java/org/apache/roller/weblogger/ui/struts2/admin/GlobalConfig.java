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

package org.apache.roller.weblogger.ui.struts2.admin;

import java.util.*;
import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.apache.roller.weblogger.WebloggerException;
import org.apache.roller.weblogger.business.PropertiesManager;
import org.apache.roller.weblogger.business.WeblogManager;
import org.apache.roller.weblogger.business.WebloggerFactory;
import org.apache.roller.weblogger.business.plugins.PluginManager;
import org.apache.roller.weblogger.business.plugins.comment.WeblogEntryCommentPlugin;
import org.apache.roller.weblogger.config.WebloggerRuntimeConfig;
import org.apache.roller.weblogger.config.runtime.ConfigDef;
import org.apache.roller.weblogger.config.runtime.PropertyDef;
import org.apache.roller.weblogger.config.runtime.RuntimeConfigDefs;
import org.apache.roller.weblogger.pojos.GlobalPermission;
import org.apache.roller.weblogger.pojos.RuntimeConfigProperty;
import org.apache.roller.weblogger.pojos.Weblog;
import org.apache.roller.weblogger.ui.struts2.util.UIAction;
import org.apache.roller.weblogger.util.Utilities;
import org.apache.struts2.dispatcher.HttpParameters;
import org.apache.struts2.dispatcher.Parameter;
import org.apache.struts2.interceptor.HttpParametersAware;
import org.apache.struts2.interceptor.ServletRequestAware;

/**
 * Action which handles editing of global configuration.
 */
// TODO: make this work @AllowedMethods({"execute","save"})
public class GlobalConfig extends UIAction implements HttpParametersAware, ServletRequestAware {

    private static final Log log = LogFactory.getLog(GlobalConfig.class);

    // the request parameters
    private HttpParameters params = HttpParameters.create().build();

    // map of config properties
    private Map<String, RuntimeConfigProperty> properties = Collections.emptyMap();

    // the runtime config def used to populate the display
    private ConfigDef globalConfigDef = null;

    // list of comment plugins
    private List<WeblogEntryCommentPlugin> pluginsList = Collections.emptyList();

    // comment plugins that are enabled.  this is what the html form submits to
    private String[] commentPlugins = new String[0];

    // work around checkbox issue in cases where user inadvertently does a
    // GET on the GlobalConfig!save URL and thus sets all checkboxes to false
    private String httpMethod = "GET";

    private final ResourceBundle bundle = ResourceBundle.getBundle("ApplicationResources");

    // weblogs for frontpage blog chooser
    private Collection<Weblog> weblogs;

    public GlobalConfig() {
        this.actionName = "globalConfig";
        this.desiredMenu = "admin";
        this.pageTitle = "configForm.title";
    }

    @Override
    public boolean isWeblogRequired() {
        return false;
    }

    @Override
    public List<String> requiredGlobalPermissionActions() {
        return Collections.singletonList(GlobalPermission.ADMIN);
    }

    /**
     * Prepare action by loading runtime properties map.
     */
    @Override
    public void myPrepare() {
        try {
            // just grab our properties map and make it available to the action
            PropertiesManager mgr = WebloggerFactory.getWeblogger().getPropertiesManager();
            setProperties(mgr.getProperties());
        } catch (WebloggerException ex) {
            log.error("Error getting runtime properties map", ex);
            addError("Unexpected error accessing Roller properties");
        }

        try {
            WeblogManager mgr = WebloggerFactory.getWeblogger().getWeblogManager();
            setWeblogs(mgr.getWeblogs(true, null, null, null, 0, -1));
        } catch (WebloggerException ex) {
            log.error("Error getting weblogs", ex);
            addError("frontpageConfig.weblogs.error");
        }

        // set config def used to draw the view
        RuntimeConfigDefs defs = WebloggerRuntimeConfig.getRuntimeConfigDefs();
        List<ConfigDef> configDefs = defs.getConfigDefs();
        for (ConfigDef configDef : configDefs) {
            if ("global-properties".equals(configDef.getName())) {
                setGlobalConfigDef(configDef);
            }
        }

        // load plugins list
        PluginManager pmgr = WebloggerFactory.getWeblogger().getPluginManager();
        setPluginsList(pmgr.getCommentPlugins());
    }

    /**
     * Display global properties editor form.
     */
    @Override
    public String execute() {
        setupCommentPlugins();
        return SUCCESS;
    }

    private void setupCommentPlugins() {
        if (!StringUtils.isEmpty(WebloggerRuntimeConfig.getProperty("users.comments.plugins"))) {
            setCommentPlugins(StringUtils.split(WebloggerRuntimeConfig.getProperty("users.comments.plugins"), ","));
        }
    }

    /**
     * Save global properties.
     */
    public String save() {
        if (!"POST".equals(httpMethod)) {
            return ERROR;
        }

        try {
            saveProperties();
        } catch (WebloggerException ex) {
            log.error("Error saving roller properties", ex);
            addError("generic.error.check.logs");
        }

        return SUCCESS;
    }

    private void saveProperties() throws WebloggerException {
        PropertiesManager mgr = WebloggerFactory.getWeblogger().getPropertiesManager();
        Map<String, RuntimeConfigProperty> updatedProperties = updateProperties();
        mgr.saveProperties(updatedProperties);
        WebloggerFactory.getWeblogger().flush();
        addMessage("generic.changes.saved");
    }

    private Map<String, RuntimeConfigProperty> updateProperties() {
        Map<String, RuntimeConfigProperty> updatedProperties = new HashMap<>(getProperties());

        for (Map.Entry<String, RuntimeConfigProperty> entry : updatedProperties.entrySet()) {
            String propName = entry.getKey();
            RuntimeConfigProperty property = entry.getValue();
            PropertyDef propertyDef = getGlobalConfigDef().getPropertyDef(propName);

            if (propertyDef == null) {
                continue;
            }

            String incomingProp = getParameter(property.getName());

            if (propertyDef.getType().equals("boolean")) {
                updateBooleanProperty(property, incomingProp);
            } else if (propertyDef.getType().equals("integer")) {
                updateIntegerProperty(property, incomingProp);
            } else if (propertyDef.getType().equals("float")) {
                updateFloatProperty(property, incomingProp);
            } else {
                updateStringProperty(property, incomingProp);
            }
        }

        updateCommentPlugins(updatedProperties);
        return updatedProperties;
    }

    private void updateBooleanProperty(RuntimeConfigProperty property, String incomingProp) {
        try {
            if (incomingProp == null) {
                property.setValue("false");
            } else {
                boolean value = Boolean.parseBoolean(incomingProp);
                property.setValue(Boolean.toString(value));
            }
            log.debug("Set boolean " + property.getName() + " = " + incomingProp);
        } catch (Exception nfe) {
            String propDesc = bundle.getString(getGlobalConfigDef().getPropertyDef(property.getName()).getKey());
            addError("ConfigForm.invalidBooleanProperty", Arrays.asList(propDesc, property.getName()));
        }
    }

    private void updateIntegerProperty(RuntimeConfigProperty property, String incomingProp) {
        try {
            if (incomingProp != null) {
                Integer.parseInt(incomingProp);
                property.setValue(incomingProp);
                log.debug("Set integer " + property.getName() + " = " + incomingProp);
            }
        } catch (NumberFormatException nfe) {
            String propDesc = bundle.getString(getGlobalConfigDef().getPropertyDef(property.getName()).getKey());
            addError("ConfigForm.invalidIntegerProperty", Arrays.asList(propDesc, property.getName()));
        }
    }

    private void updateFloatProperty(RuntimeConfigProperty property, String incomingProp) {
        try {
            if (incomingProp != null) {
                Float.parseFloat(incomingProp);
                property.setValue(incomingProp);
                log.debug("Set float " + property.getName() + " = " + incomingProp);
            }
        } catch (NumberFormatException nfe) {
            String propDesc = bundle.getString(getGlobalConfigDef().getPropertyDef(property.getName()).getKey());
            addError("ConfigForm.invalidFloatProperty", Arrays.asList(propDesc, property.getName()));
        }
    }

    private void updateStringProperty(RuntimeConfigProperty property, String incomingProp) {
        if (incomingProp != null) {
            property.setValue(incomingProp.trim());
            log.debug("Set string " + property.getName() + " = " + incomingProp);
        } else if (!getGlobalConfigDef().getPropertyDef(property.getName()).getName().equals("users.comments.plugins")) {
            addError("ConfigForm.invalidProperty", property.getName());
        }
    }

    private void updateCommentPlugins(Map<String, RuntimeConfigProperty> updatedProperties) {
        if (getCommentPlugins().length > 0) {
            String enabledPlugins = StringUtils.join(getCommentPlugins(), ",");
            updatedProperties.get("users.comments.plugins").setValue(enabledPlugins);
        }
    }

    @Override
    public void setParameters(HttpParameters parameters) {
        this.params = parameters;

        if (log.isDebugEnabled()) {
            log.debug("Parameter map:");

            for (Map.Entry<String, Parameter> entry : parameters.entrySet()) {
                log.debug(entry.getKey() + " = " + Utilities.stringArrayToString(entry.getValue().getMultipleValues(), ","));
            }
        }
    }

    // convenience method for getting a single parameter as a String
    private String getParameter(String key) {
        return this.params.get(key).getValue();
    }

    public Map<String, RuntimeConfigProperty> getProperties() {
        return properties;
    }

    public void setProperties(Map<String, RuntimeConfigProperty> properties) {
        this.properties = properties;
        for (Map.Entry<String, RuntimeConfigProperty> entry : properties.entrySet()) {
            log.debug("Got " + entry.getKey() + " = " + entry.getValue().getValue());
        }
    }

    public ConfigDef getGlobalConfigDef() {
        return globalConfigDef;
    }

    public void setGlobalConfigDef(ConfigDef globalConfigDef) {
        this.globalConfigDef = globalConfigDef;
    }

    public List<WeblogEntryCommentPlugin> getPluginsList() {
        return pluginsList;
    }

    public void setPluginsList(List<WeblogEntryCommentPlugin> pluginsList) {
        this.pluginsList = pluginsList;
    }

    public String[] getCommentPlugins() {
        return commentPlugins.clone();
    }

    public void setCommentPlugins(String[] commentPlugins) {
        this.commentPlugins = commentPlugins.clone();
    }

    @Override
    public void setServletRequest(HttpServletRequest req) {
        httpMethod = req.getMethod();
    }

    public Collection<Weblog> getWeblogs() {
        return weblogs;
    }

    public void setWeblogs(Collection<Weblog> weblogs) {
        this.weblogs = weblogs;
    }
}