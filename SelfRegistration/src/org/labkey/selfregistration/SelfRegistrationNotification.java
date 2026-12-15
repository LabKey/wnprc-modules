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
package org.labkey.selfregistration;

import jakarta.mail.Message;
import org.labkey.api.data.Container;
import org.labkey.api.data.ContainerManager;
import org.labkey.api.module.Module;
import org.labkey.api.module.ModuleLoader;
import org.labkey.api.query.QueryUrls;
import org.labkey.api.security.User;
import org.labkey.api.util.LinkBuilder;
import org.labkey.api.util.MailHelper;

import java.text.SimpleDateFormat;
import java.util.Date;
import org.labkey.api.util.PageFlowUtil;
import org.labkey.api.view.ActionURL;

import static org.labkey.api.search.SearchService._log;

public class SelfRegistrationNotification
{
    public String rowId;

    protected final static SimpleDateFormat _dateTimeFormat = new SimpleDateFormat("yyyy-MM-dd kk:mm");
    protected final static SimpleDateFormat _dateFormat = new SimpleDateFormat("yyyy-MM-dd");
    protected final static SimpleDateFormat _timeFormat = new SimpleDateFormat("kk:mm");
    protected static String _recepientEmails = "";
    protected final static String _fromEmail = "ehr-do-not-reply@primate.wisc.edu";
    protected final static String _issueTrackerDefName = "userregistrations";

    public static Module srModule = ModuleLoader.getInstance().getModule(SelfRegistrationModule.NAME);

    public SelfRegistrationNotification(String rowid)
    {
        rowId = rowid;
        _recepientEmails = srModule.getModuleProperties().get(SelfRegistrationModule.EMAIL_NOTIFICATION_SEND_TO_LIST).getEffectiveValue(ContainerManager.getRoot());
    }

    public String getName()
    {
        return "Self Registration Notification";
    }

    public String getScheduleDescription()
    {
        return "As soon as Self Registration is submitted";
    }

    public String getDescription()
    {
        return "This notification gets sent every time there is a new Self Registration form submitted";
    }

    public String getEmailSubject(Container c)
    {
        return "[EHR Services] New Self Registration Form Submitted on " + _dateTimeFormat.format(new Date());
    }

    public String getMessageBodyHTML(Container issueContainer)
    {
        final StringBuilder msg = new StringBuilder();
        Date now = new Date();
        msg.append("<p>There was a new self registration request submitted on: " +
                _dateFormat.format(now) +
                " at " +
                _timeFormat.format(now) +
                ".</p>");

        ActionURL details = new ActionURL("issues", "details", issueContainer).addParameter("issueId", rowId);
        ActionURL all = PageFlowUtil.urlProvider(QueryUrls.class).urlExecuteQuery(issueContainer, "issues", _issueTrackerDefName);
        msg.append("<p>Click ").append(LinkBuilder.simpleLink("here", details.getURIString())).append(" to review the request.</p>");
        msg.append("<p>View all of the self registrations ").append(LinkBuilder.simpleLink("here", all.getURIString())).append(".</p>");

        return msg.toString();
    }

    public void sendManually (Container container, User user)
    {
        //Collection<UserPrincipal> recipients = getRecipients(container);
        sendMessage(getEmailSubject(container),getMessageBodyHTML(container),user,container);

    }

    public void sendMessage(String subject, String bodyHtml, User currentUser, Container container)
    {
        _log.info("SelfRegistrationNotification.java: sending self registration email...");
        try
        {
            //List<Address> addresses = NotificationService.get().getEmailsForPrincipal(u);
            MailHelper.MultipartMessage msg = MailHelper.createMultipartMessage();
            msg.setFrom(_fromEmail);
            msg.setSubject(subject);

            if (_recepientEmails.length() == 0)
            {
                _log.warn("SelfRegistrationNotification.java: no email addresses, unable to send email");
                return;
            }

            msg.setRecipients(Message.RecipientType.TO, _recepientEmails);
            msg.setEncodedHtmlContent(bodyHtml);

            MailHelper.send(msg, currentUser, container);
            _log.info("SelfRegistrationNotification.java: email sent.");
        }
        catch (Exception e)
        {
            _log.error("SelfRegistrationNotification.java: unable to send email", e);
        }
    }

}
