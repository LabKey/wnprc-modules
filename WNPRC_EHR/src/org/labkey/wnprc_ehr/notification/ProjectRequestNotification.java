/*
 * Copyright (c) 2020-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.labkey.wnprc_ehr.notification;

import jakarta.mail.Address;
import jakarta.mail.Message;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.data.Container;
import org.labkey.api.exp.list.ListDefinition;
import org.labkey.api.ldk.notification.EmailLinks;
import org.labkey.api.ldk.notification.NotificationService;
import org.labkey.api.module.Module;
import org.labkey.api.module.ModuleLoader;
import org.labkey.api.security.User;
import org.labkey.api.security.UserPrincipal;
import org.labkey.api.util.MailHelper;
import org.labkey.wnprc_ehr.WNPRC_EHRModule;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import static org.labkey.api.search.SearchService._log;

public class ProjectRequestNotification extends AbstractEHRNotification
{
    public Integer rowId;
    public User currentUser;
    private @Nullable ListDefinition _list;

    public ProjectRequestNotification(Module owner)
    {
        super(owner);
    }

    public ProjectRequestNotification(Module owner, User currentuser, @Nullable ListDefinition list)
    {
        super(owner);
        currentUser = currentuser;
        _list = list;
    }

    public ProjectRequestNotification(Module owner, Integer key, User currentuser, @Nullable ListDefinition list)
    {
        super(owner);
        rowId = key;
        currentUser = currentuser;
        _list = list;
    }

    @Override
    public String getCategory()
    {
        return ModuleLoader.getInstance().getModule(WNPRC_EHRModule.class).getName();
    }

    public String getName()
    {
        return "Project Request Notification";
    }

    public String getScheduleDescription()
    {
        return "As soon as Project Request is submitted";
    }

    public String getDescription()
    {
        return "This notification gets sent every time there is a new Project Request form submitted";
    }

    @Override
    public String getEmailSubject(Container c)
    {
        return "[IDS Services] New Project Request Submitted on " + _dateTimeFormat.format(new Date());
    }

    @Override
    public String getMessageBodyHTML(Container c, User u)
    {
        final StringBuilder msg = new StringBuilder();
        Date now = new Date();
        msg.append("<p>There was a new project request submitted on: " +
                AbstractEHRNotification._dateFormat.format(now) +
                " at " +
                AbstractEHRNotification._timeFormat.format(now) +
                ".</p>");

        if (_list != null)
        {
            msg.append("<p>Click ").append(EmailLinks.link("here", _list.urlDetails(rowId))).append(" to review the request.</p>");
            msg.append("<p>View all of the project requests ").append(EmailLinks.link("here", _list.urlShowData())).append(".</p>");
        }

        return msg.toString();
    }

    public void sendManually (Container container, User user)
    {
        Collection<UserPrincipal> recipients = getRecipients(container);
        sendMessage(getEmailSubject(container),getMessageBodyHTML(container,user),recipients,user,container);

    }

    public Collection<UserPrincipal> getRecipients(Container container)
    {
        return NotificationService.get().getRecipients(this, container);
    }

    public void sendMessage(String subject, String bodyHtml, Collection<UserPrincipal> recipients, User currentUser, Container container)
    {
        _log.info("ProjectRequestNotification.java: sending Project request email...");
        try
        {
            MailHelper.MultipartMessage msg = MailHelper.createMultipartMessage();
            msg.setFrom(NotificationService.get().getReturnEmail(container));
            msg.setSubject(subject);

            List<String> emails = new ArrayList<>();
            for (UserPrincipal u : recipients)
            {
                List<Address> addresses = NotificationService.get().getEmailsForPrincipal(u);
                if (addresses != null)
                {
                    for (Address a : addresses)
                    {
                        if (a.toString() != null)
                            emails.add(a.toString());
                    }
                }
            }

            if (emails.size() == 0)
            {
                _log.warn("ProjectRequestNotification.java: no emails, unable to send EHR trigger script email");
                return;
            }

            msg.setRecipients(Message.RecipientType.TO, StringUtils.join(emails, ","));
            msg.setEncodedHtmlContent(bodyHtml);

            MailHelper.send(msg, currentUser, container);
        }
        catch (Exception e)
        {
            _log.error("ProjectRequestNotification.java: unable to send email from EHR trigger script", e);
        }
    }

}
