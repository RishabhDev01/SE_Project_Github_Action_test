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

package org.apache.roller.weblogger.business.themes;

import org.apache.commons.lang3.StringUtils;
import org.apache.roller.weblogger.pojos.TemplateRendition.RenditionType;
import org.apache.roller.weblogger.pojos.TemplateRendition.TemplateLanguage;
import org.apache.roller.weblogger.pojos.ThemeTemplate.ComponentType;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * The parser for theme xml descriptors.
 *
 * This class unmarshalls a theme descriptor into a set of objects.
 */
public class ThemeMetadataParser {

    /**
     * Unmarshall the given input stream into our defined
     * set of Java objects.
     **/
    public ThemeMetadata unmarshall(InputStream instream)
            throws ThemeParsingException, IOException, JDOMException {
        
        if (instream == null) {
            throw new IOException("InputStream is null!");
        }
        
        ThemeMetadata theme = new ThemeMetadata();
        
        Document doc = parseDocument(instream);
        Element root = doc.getRootElement();
        
        parseThemeMetadata(theme, root);
        
        parsePreviewImage(theme, root);
        
        parseStylesheet(theme, root);
        
        parseResources(theme, root);
        
        parseTemplates(theme, root);
        
        validateThemeMetadata(theme);
        
        return theme;
    }

    private Document parseDocument(InputStream instream) throws JDOMException, IOException {
        SAXBuilder builder = new SAXBuilder();
        return builder.build(instream);
    }

    private void parseThemeMetadata(ThemeMetadata theme, Element root) {
        theme.setId(root.getChildText("id"));
        theme.setName(root.getChildText("name"));
        theme.setDescription(root.getChildText("description"));
        theme.setAuthor(root.getChildText("author"));
        theme.setDualTheme("true".equalsIgnoreCase(root.getChildText("dualTheme")));
    }

    private void parsePreviewImage(ThemeMetadata theme, Element root) throws ThemeParsingException {
        Element previewImage = root.getChild("preview-image");
        if (previewImage != null) {
            theme.setPreviewImage(previewImage.getAttributeValue("path"));
        } else {
            throw new ThemeParsingException("No preview image specified");
        }
    }

    private void parseStylesheet(ThemeMetadata theme, Element root) throws ThemeParsingException {
        Element stylesheet = root.getChild("stylesheet");
        if (stylesheet != null) {
            theme.setStylesheet(elementToStylesheet(stylesheet));
        }
    }

    private void parseResources(ThemeMetadata theme, Element root) {
        List<Element> resources = root.getChildren("resource");
        for (Element resource : resources) {
            theme.addResource(resource.getAttributeValue("path"));
        }
    }

    private void parseTemplates(ThemeMetadata theme, Element root) throws ThemeParsingException {
        List<Element> templates = root.getChildren("template");
        boolean weblogActionTemplate = false;
        for (Element template : templates) {
            ThemeMetadataTemplate tmpl = elementToTemplateMetadata(template);
            theme.addTemplate(tmpl);
            if (ComponentType.WEBLOG.equals(tmpl.getAction())) {
                weblogActionTemplate = true;
            }
        }
        if (!weblogActionTemplate) {
            throw new ThemeParsingException("did not find a template of action = 'weblog'");
        }
    }

    private void validateThemeMetadata(ThemeMetadata theme) throws ThemeParsingException {
        if (StringUtils.isEmpty(theme.getId()) || StringUtils.isEmpty(theme.getName())) {
            throw new ThemeParsingException("'id' and 'name' are required theme elements");
        }
    }

    private ThemeMetadataTemplate elementToTemplateMetadata(Element element)
            throws ThemeParsingException {
        ThemeMetadataTemplate template = new ThemeMetadataTemplate();
        template.setName(element.getChildText("name"));
        template.setDescription(element.getChildText("description"));
        template.setLink(element.getChildText("link"));
        template.setContentType(element.getChildText("contentType"));
        template.setAction(getComponentType(element));
        parseRenditions(template, element);
        parseNavbarAndHidden(template, element);
        validateTemplate(template);
        return template;
    }

    private ComponentType getComponentType(Element element) throws ThemeParsingException {
        String actionString = element.getAttributeValue("action");
        if (StringUtils.isEmpty(actionString)) {
            throw new ThemeParsingException("Template must contain an 'action' element");
        } else {
            try {
                return ComponentType.valueOf(actionString.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ThemeParsingException("Unknown template action value '" + actionString + "'");
            }
        }
    }

    private void parseRenditions(ThemeMetadataTemplate template, Element element) throws ThemeParsingException {
        List<Element> renditionList = element.getChildren("rendition");
        for (Element renditionElement : renditionList) {
            ThemeMetadataTemplateRendition rendition = new ThemeMetadataTemplateRendition();
            rendition.setType(getRenditionType(renditionElement));
            rendition.setTemplateLang(getTemplateLanguage(renditionElement));
            rendition.setContentsFile(renditionElement.getChildText("contentsFile"));
            if (StringUtils.isEmpty(rendition.getContentsFile())) {
                throw new ThemeParsingException("Rendition must contain a 'contentsFile' element");
            }
            template.addTemplateRendition(rendition);
        }
    }

    private RenditionType getRenditionType(Element renditionElement) throws ThemeParsingException {
        String renditionValue = renditionElement.getAttributeValue("type");
        if (renditionValue != null) {
            try {
                return RenditionType.valueOf(renditionValue.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ThemeParsingException("Invalid rendition type " + renditionValue + " found.");
            }
        } else {
            // default to standard if type not provided, as most templates are single-rendition
            return RenditionType.STANDARD;
        }
    }

    private TemplateLanguage getTemplateLanguage(Element renditionElement) throws ThemeParsingException {
        String templateString = renditionElement.getChildText("templateLanguage");
        if (StringUtils.isEmpty(templateString)) {
            throw new ThemeParsingException("rendition must contain a 'templateLanguage' element");
        } else {
            try {
                return TemplateLanguage.valueOf(templateString.toUpperCase());
            } catch (IllegalArgumentException e) {
                throw new ThemeParsingException("Unknown templateLanguage value '" + templateString + "'");
            }
        }
    }

    private void parseNavbarAndHidden(ThemeMetadataTemplate template, Element element) {
        String navbar = element.getChildText("navbar");
        if ("true".equalsIgnoreCase(navbar)) {
            template.setNavbar(true);
        }
        String hidden = element.getChildText("hidden");
        if ("true".equalsIgnoreCase(hidden)) {
            template.setHidden(true);
        }
    }

    private void validateTemplate(ThemeMetadataTemplate template) throws ThemeParsingException {
        if (StringUtils.isEmpty(template.getName())) {
            throw new ThemeParsingException("templates must contain a 'name' element");
        }
    }

    private ThemeMetadataTemplate elementToStylesheet(Element element)
            throws ThemeParsingException {
        ThemeMetadataTemplate template = new ThemeMetadataTemplate();
        template.setName(element.getChildText("name"));
        template.setDescription(element.getChildText("description"));
        template.setLink(element.getChildText("link"));
        template.setContentType(element.getChildText("contentType"));
        template.setAction(ComponentType.STYLESHEET);
        parseRenditions(template, element);
        validateStylesheet(template);
        return template;
    }

    private void validateStylesheet(ThemeMetadataTemplate template) throws ThemeParsingException {
        if (StringUtils.isEmpty(template.getName())) {
            throw new ThemeParsingException("stylesheet must contain a 'name' element");
        }
        if (StringUtils.isEmpty(template.getLink())) {
            throw new ThemeParsingException("stylesheet must contain a 'link' element");
        }
    }
}