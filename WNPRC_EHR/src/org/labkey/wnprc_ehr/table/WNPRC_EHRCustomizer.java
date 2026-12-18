/*
 * Copyright (c) 2018-2026 Board of Regents of the University of Wisconsin System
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
package org.labkey.wnprc_ehr.table;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.collections.CaseInsensitiveHashSet;
import org.labkey.api.data.AbstractTableInfo;
import org.labkey.api.data.BaseColumnInfo;
import org.labkey.api.data.ColumnInfo;
import org.labkey.api.data.CompareType;
import org.labkey.api.data.Container;
import org.labkey.api.data.DataColumn;
import org.labkey.api.data.DbSchema;
import org.labkey.api.data.DbSchemaType;
import org.labkey.api.data.DisplayColumn;
import org.labkey.api.data.DisplayColumnFactory;
import org.labkey.api.data.JdbcType;
import org.labkey.api.data.RenderContext;
import org.labkey.api.data.SQLFragment;
import org.labkey.api.data.TableInfo;
import org.labkey.api.data.TableSelector;
import org.labkey.api.data.WrappedColumn;
import org.labkey.api.ehr.EHRService;
import org.labkey.api.exp.api.StorageProvisioner;
import org.labkey.api.ldk.table.AbstractTableCustomizer;
import org.labkey.api.query.DefaultSchema;
import org.labkey.api.query.ExprColumn;
import org.labkey.api.query.FieldKey;
import org.labkey.api.query.LookupForeignKey;
import org.labkey.api.query.QueryDefinition;
import org.labkey.api.query.QueryException;
import org.labkey.api.query.QueryForeignKey;
import org.labkey.api.query.QueryService;
import org.labkey.api.query.UserSchema;
import org.labkey.api.security.User;
import org.labkey.api.security.permissions.AdminPermission;
import org.labkey.api.study.Dataset;
import org.labkey.api.study.DatasetTable;
import org.labkey.api.study.Study;
import org.labkey.api.study.StudyService;
import org.labkey.api.util.GUID;
import org.labkey.api.util.HtmlString;
import org.labkey.api.util.HtmlStringBuilder;
import org.labkey.api.util.LinkBuilder;
import org.labkey.api.util.PageFlowUtil;
import org.labkey.api.util.StringExpressionFactory;
import org.labkey.api.view.ActionURL;
import org.labkey.api.writer.HtmlWriter;
import org.labkey.dbutils.api.SimplerFilter;
import org.labkey.wnprc_ehr.security.permissions.WNPRCAnimalRequestsEditPermission;
import org.labkey.wnprc_ehr.security.permissions.WNPRCAnimalRequestsViewPermission;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class WNPRC_EHRCustomizer extends AbstractTableCustomizer
{
    protected static final Logger _log = LogManager.getLogger(WNPRC_EHRCustomizer.class);
    private final Map<Container, DefaultSchema> _defaultSchemas = new HashMap<>();
    public WNPRC_EHRCustomizer()
    {

    }

    @Override
    public void customize(TableInfo table)
    {
        if (table instanceof AbstractTableInfo)
        {
            customizeColumns((AbstractTableInfo)table);

            if (table.getName().equalsIgnoreCase("Animal") && table.getSchema().getName().equalsIgnoreCase("study"))
                customizeAnimalTable((AbstractTableInfo) table);
            else if (table.getName().equalsIgnoreCase("Birth") && table.getSchema().getName().equalsIgnoreCase("study"))
                customizeBirthTable((AbstractTableInfo) table);
            else if (table.getName().equalsIgnoreCase("protocol") && table.getSchema().getName().equalsIgnoreCase("ehr"))
                customizeProtocolTable((AbstractTableInfo)table);
            else if (table.getName().equalsIgnoreCase("breeding_encounters") && table.getSchema().getName().equalsIgnoreCase("study")) {
                customizeBreedingEncountersTable((AbstractTableInfo) table);
            } else if (table.getName().equalsIgnoreCase("pregnancies") && table.getSchema().getName().equalsIgnoreCase("study")) {
                customizePregnanciesTable((AbstractTableInfo) table);
            } else if (table.getName().equalsIgnoreCase("housing") && table.getSchema().getName().equalsIgnoreCase("study")) {
                customizeHousingTable((AbstractTableInfo) table);
            } else if (matches(table, "ehr", "project")) {
                customizeProjectTable((AbstractTableInfo) table);
            } else if (matches(table, "study", "feeding")) {
                customizeFeedingTable((AbstractTableInfo) table);
            } else if (matches(table, "study", "demographics")) {
                customizeDemographicsTable((AbstractTableInfo) table);
            } else if (matches(table, "ehr", "tasks")) {
                customizeTasksTable((AbstractTableInfo) table);
            } else if (matches(table, "wnprc", "animal_requests")) {
                customizeAnimalRequestsTable((AbstractTableInfo) table);
            }
            else if (matches(table, "study", "anesthesiaRecovery")) {
                customizeAnesthesiaRecoveryTable((AbstractTableInfo) table);
            }
            else if (matches(table, "wnprc_ios_app", "session_log")) {
                customizeSessionLogTable((AbstractTableInfo) table);
            }
            else if (table.getName().equalsIgnoreCase("waterOrders")) {
                appendEnddateFuture((AbstractTableInfo) table, "enddate");
            }

            if (table instanceof DatasetTable ds) {
                appendHousingAtTimeCol(table.getUserSchema(), (AbstractTableInfo) ds, "date");
            }

        }
    }

    private void customizeColumns(AbstractTableInfo ti)
    {
        var project = ti.getMutableColumn("project");
        if (project != null)
        {
            project.setFormat("00000000");
        }

        customizeRoomCol(ti, "room");
        customizeRoomCol(ti, "room1");
        customizeRoomCol(ti, "room2");
    }

    private void customizeRoomCol(AbstractTableInfo ti, String columnName)
    {
        var room = ti.getMutableColumn(columnName);
        if (room != null)
        {
            if (!ti.getName().equalsIgnoreCase("rooms"))
            {
                // Configure the FK to show the raw value to improve performance, since the database can avoid
                // doing the join in many cases
                Container ehrContainer = EHRService.get().getEHRStudyContainer(ti.getUserSchema().getContainer());
                if (ehrContainer != null)
                {
                    UserSchema us = getUserSchema(ti, "ehr_lookups", ehrContainer);
                    if (us != null)
                    {
                        room.setFk(QueryForeignKey.from(us, ti.getContainerFilter())
                                .container(ehrContainer)
                                .table("rooms")
                                .key("room")
                                .display("room")
                                .raw(true));
                    }
                }
            }
        }
    }

    private ColumnInfo getPkCol(TableInfo ti)
    {
        List<ColumnInfo> pks = ti.getPkColumns();
        return (pks.size() != 1) ? null : pks.getFirst();
    }

    private boolean hasAnimalLookup(AbstractTableInfo ti)
    {
        var idCol = ti.getMutableColumn("Id");
        return idCol != null && idCol.getFk() != null && idCol.getFk().getLookupTableName().equalsIgnoreCase("animal");
    }

    private boolean hasTable(AbstractTableInfo ti, @Nullable Container targetContainer, String schemaName, String queryName)
    {
        if (targetContainer == null)
            targetContainer = ti.getUserSchema().getContainer();

        UserSchema us = getUserSchema(ti, schemaName, targetContainer);
        if (us == null)
            return false;

        CaseInsensitiveHashSet names = new CaseInsensitiveHashSet(us.getTableNames());
        return names.contains(queryName);
    }
    private void appendHousingAtTimeCol(UserSchema ehrSchema, AbstractTableInfo ds, final String dateColName)
    {
        if (!hasTable(ds, ehrSchema.getContainer(), "study", "housing"))
            return;

        String name = "housingAtTime";
        if (ds.getColumn(name, false) != null){
            ColumnInfo existing = ds.getColumn("housingAtTime", false);
            if (existing != null)
                ds.removeColumn(existing);
        }

        final ColumnInfo pkCol = getPkCol(ds);
        if (pkCol == null)
            return;

        ColumnInfo dateCol = ds.getColumn(dateColName);
        if (dateCol == null)
            return;

        WrappedColumn col = new WrappedColumn(pkCol, name);
        col.setLabel("Housing At Time");
        col.setReadOnly(true);
        col.setIsUnselectable(true);
        col.setUserEditable(false);

        if (!hasAnimalLookup(ds))
            return;

        final String targetSchemaName = ds.getUserSchema().getName();
        final Container targetSchemaContainer = ds.getUserSchema().getContainer();
        final User u = ds.getUserSchema().getUser();
        final String schemaName = ds.getPublicSchemaName();
        final String queryName = ds.getName();
        final String ehrPath = ehrSchema.getContainer().getPath();

        col.setFk(new LookupForeignKey(){
            @Override
            public TableInfo getLookupTableInfo()
            {
                String name = queryName + "_housingAtTime";
                UserSchema targetSchema = ds.getUserSchema().getDefaultSchema().getUserSchema(targetSchemaName);
                QueryDefinition qd = QueryService.get().createQueryDef(u, targetSchemaContainer, targetSchema, name);
                qd.setSql("SELECT\n" +
                        "sd." + pkCol.getFieldKey().toSQLString() + ",\n" +
                        "cast((\n" +
                        "  SELECT group_concat(DISTINCT h.room, chr(10)) as room FROM \"" + ehrPath + "\".study.Housing h\n" +
                        "  WHERE sd.id = h.id AND h.date <= sd." + dateColName + " AND (sd." + dateColName + " < h.enddateTimeCoalesced" + " OR d.death = h.enddateTimeCoalesced" + ")\n" +
                        "  AND h.qcstate.publicdata = true\n" +
                        ") as varchar) as RoomAtTime,\n" +
                        "cast((\n" +
                        "  SELECT group_concat(DISTINCT h.cageNew, chr(10)) as cage FROM \"" + ehrPath + "\".study.Housing h\n" +
                        "  WHERE sd.id = h.id AND h.date <= sd." + dateColName + " AND (sd." + dateColName + " < h.enddateTimeCoalesced" + " OR d.death = h.enddateTimeCoalesced" + ")\n" +
                        "  AND h.qcstate.publicdata = true\n" +
                        ") as varchar) as CageAtTime,\n" +
                        "FROM \"" + schemaName + "\".\"" + queryName + "\" sd " +
                        "LEFT JOIN \"" + ehrPath + "\".study.demographics d ON (d.id = sd.id)\n");
                qd.setIsTemporary(true);

                List<QueryException> errors = new ArrayList<>();
                TableInfo ti = qd.getTable(errors, true);
                if (!errors.isEmpty() || ti == null)
                {
                    _log.warn("Error creating housing at time lookup table for: {}.{} in container: {}", schemaName, queryName, targetSchema.getContainer().getPath());
                    for (QueryException e : errors)
                    {
                        _log.error("Lookup table QueryException: {}", e.getMessage(), e);
                    }
                }
                if (ti == null)
                {
                    return null;
                }

                var roomAtTime = (BaseColumnInfo)ti.getColumn("RoomAtTime");
                if (ti instanceof AbstractTableInfo)
                    roomAtTime.setFk(new QueryForeignKey(getUserSchema((AbstractTableInfo) ti, "ehr_lookups"), null, "rooms", "room", "room"));
                else
                    _log.error("Table is not AbstractTableInfo: {}", ti.getPublicName());

                ((BaseColumnInfo)ti.getColumn(pkCol.getName())).setHidden(true);
                ((BaseColumnInfo)ti.getColumn(pkCol.getName())).setKeyField(true);

                return ti;
            }
        });

        ds.addColumn(col);
    }

    private void customizeTasksTable(AbstractTableInfo ti)
    {
        UserSchema us = ti.getUserSchema();

        BaseColumnInfo rowIdCol = (BaseColumnInfo) ti.getColumn("rowid");
        if (rowIdCol != null && us != null)
        {
            rowIdCol.setDisplayColumnFactory(colInfo -> new DataColumn(colInfo)
            {
                @Override
                public void renderGridCellContents(RenderContext ctx, HtmlWriter out)
                {
                    Integer rowId = (Integer) ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "rowid"));
                    String taskId = ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "taskid")).toString();
                    String formType = (String) ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "formtype"));

                    if (formType != null && isExt4Form("form", formType))
                    {
                        ActionURL url = new ActionURL("ehr", "dataEntryFormDetails.view", us.getContainer());
                        if ("Research Ultrasounds".equalsIgnoreCase(formType)) {
                            formType = "Research Ultrasounds Task";
                        }
                        url.addParameter("formtype", formType);
                        url.addParameter("taskid", taskId);

                        out.write(LinkBuilder.simpleLink(HtmlString.of(rowId), url));
                    } else {
                        super.renderGridCellContents(ctx, out);
                    }
                }

                @Override
                public Object getDisplayValue(RenderContext ctx)
                {
                    return ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "rowid"));
                }
            });

            BaseColumnInfo updateTitleCol = (BaseColumnInfo) ti.getColumn("title");
            if (updateTitleCol != null && us != null)
            {
                updateTitleCol.setDisplayColumnFactory(colInfo -> new DataColumn(colInfo)
                {
                    @Override
                    public void addQueryFieldKeys(Set<FieldKey> keys)
                    {
                        super.addQueryFieldKeys(keys);
                        keys.add(new FieldKey(getBoundColumn().getFieldKey().getParent(), "updateTitle"));
                        keys.add(new FieldKey(getBoundColumn().getFieldKey().getParent(), "taskid"));
                        keys.add(new FieldKey(getBoundColumn().getFieldKey().getParent(), "formtype"));
                        keys.add(FieldKey.fromParts("taskid","qcstate","label"));
                    }

                    @Override
                    public void renderGridCellContents(RenderContext ctx, HtmlWriter out)
                    {
                        String updateTitle = (String) ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "updateTitle"));
                        String taskId = (String) ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "taskid"));
                        String formType = (String) ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "formtype"));
                        String qcState = (String) ctx.get(FieldKey.fromParts("taskid","qcstate","label"));

                        if (formType != null && isExt4Form("form", formType))
                        {
                            ActionURL url = new ActionURL("ehr", "dataEntryForm.view", us.getContainer());
                            if ("Research Ultrasounds".equalsIgnoreCase(formType))
                            {
                                formType = "Research Ultrasounds Review";
                            }
                            url.addParameter("formType", formType);
                            url.addParameter("taskid", taskId);

                            out.write(LinkBuilder.simpleLink(updateTitle, url));
                        }
                        else
                        {
                            if ("Necropsy".equalsIgnoreCase(formType) && qcState.contains("Request"))
                            {
                                ActionURL url = new ActionURL("ehr", "dataEntryForm.view", us.getContainer());
                                formType = "NecropsyRequest";
                                url.addParameter("formType", formType);
                                SimplerFilter filter = new SimplerFilter("taskid", CompareType.EQUAL, taskId);
                                TableInfo necropsyTable = getRealTableForDataset(ti, "necropsy");

                                TableSelector ts = new TableSelector(necropsyTable, filter, null);
                                String requestid;
                                if (ts.getMap() != null && ts.getMap().get("requestid") != null)
                                {
                                    requestid = (String) ts.getMap().get("requestid");
                                    url.addParameter("requestid",requestid);
                                }

                                StringBuilder urlString = new StringBuilder();
                                urlString.append("<a href=\"" + PageFlowUtil.filter(url) + "\">");
                                urlString.append(PageFlowUtil.filter(updateTitle));
                                urlString.append("</a>");
                                out.write(urlString.toString());

                            } else
                            {
                                super.renderGridCellContents(ctx, out);
                            }

                        }
                    }
                });
            }
        }
    }

    private void customizeProjectTable(AbstractTableInfo ti)
    {
        String investigatorName = "investigatorName";
        SQLFragment sql = new SQLFragment("COALESCE((SELECT " +
                "(CASE WHEN lastName IS NOT NULL AND firstName IS NOT NULL " +
                            "THEN (lastName ||', '|| firstName) " +
                        "WHEN lastName IS NOT NULL AND firstName IS NULL " +
                            "THEN lastName " +
                        "ELSE " +
                            "firstName " +
                        "END) AS investigatorWithName " +
                "from ehr.investigators where rowid = " + ExprColumn.STR_TABLE_ALIAS + ".investigatorId), " + ExprColumn.STR_TABLE_ALIAS + ".inves)");
        ExprColumn newCol = new ExprColumn(ti, investigatorName, sql, JdbcType.VARCHAR);
        newCol.setLabel("Investigator");
        newCol.setDescription("This column shows the name of the investigator on the project. It first checks if there is an investigatorId, and if not defaults to the old inves column.");
        ti.addColumn(newCol);
    }

    private void customizeFeedingTable(AbstractTableInfo ti)
    {
        // this number is representative of 12/17 ratio
        double d = .705882;
        double conv = d;
        double invconv = 1/d;
        String chowConversion = "chowConversion";
        Container ehrContainer = EHRService.get().getEHRStudyContainer(ti.getUserSchema().getContainer());
        GUID ehrEntityId = ehrContainer.getEntityId();
        SQLFragment sql = new SQLFragment("(SELECT " +
               " (CASE WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'log' and container ='"+ ehrEntityId.toString() + "')" +
                    "THEN (ROUND(amount*"+ conv + ") || ' flower')" +
                "WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'log (gluten-free)' and container ='"+ ehrEntityId.toString() + "')" +
                    "THEN (ROUND(amount*"+ conv + ") || ' flower')" +
                "WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'flower' and container ='" + ehrEntityId.toString() + "')" +
                    "THEN (ROUND(amount*" + invconv + ") || ' log')" +
                "ELSE " +
                    " 'bad data'" +
                "END) as ChowConversion)");
        ExprColumn newCol = new ExprColumn(ti, chowConversion, sql, JdbcType.VARCHAR);
        newCol.setLabel("Chow Conversion");
        newCol.setDescription("This column shows the calculated conversion amount between log and flower chows. The current conversion is 12g log <=> 17g flower.");
        ti.addColumn(newCol);

        String chowLookup = "chowLookup";
        SQLFragment sql2 = new SQLFragment("(SELECT " +
                " (CASE WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'log' and container ='"+ ehrEntityId.toString() + "')" +
                    "THEN (CAST (amount as text) || ' log')" +
                "WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'log (gluten-free)' and container ='"+ ehrEntityId.toString() + "')" +
                    "THEN (CAST (amount as text) || ' log (gluten-free)')" +
                "WHEN " + ExprColumn.STR_TABLE_ALIAS + ".type = (SELECT Rowid from ehr_lookups.lookups where set_name = 'feeding_types' and value = 'flower' and container ='"+ ehrEntityId.toString() + "')" +
                    "THEN (CAST (amount as text) || ' flower')" +
                "ELSE " +
                    " 'bad data'" +
                "END) as ChowLookup)");
        ExprColumn newCol2 = new ExprColumn(ti, chowLookup, sql2, JdbcType.VARCHAR);
        newCol2.setLabel("Chow Lookup");
        ti.addColumn(newCol2);

    }

    private void customizeAnesthesiaRecoveryTable(AbstractTableInfo ti) {
        // Defines new 'start time' customized column and display name.
        String recoveryStartTimeColumnName = "recoveryStartTime";
        String recoveryStartTimeDisplayName = "Recovery Start Time";
        String recoveryStartTimeDescription = "This column shows the calculated original start time for this specific recovery (the date/time the first observation was made).";
        // Creates SQL script to define what to show in column.
        SQLFragment sql = new SQLFragment("(SELECT sub.date FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation != 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn newCol = new ExprColumn(ti, recoveryStartTimeColumnName, sql, JdbcType.TIMESTAMP);
        newCol.setLabel(recoveryStartTimeDisplayName);
        newCol.setDescription(recoveryStartTimeDescription);
        ti.addColumn(newCol);

        // Defines new 'taskId' customized column and display name.
        String taskIdColumnName = "taskid";
        String taskIdDisplayName = "Task ID";
        String taskIdDescription = "This column shows the task corresponding to this row's recoveryId.";
        // Creates SQL script to define what to show.
        SQLFragment taskIdSql = new SQLFragment(ExprColumn.STR_TABLE_ALIAS + ".recoveryId");
        // Compiles data and creates new column to insert.
        ExprColumn taskIdColumn = new ExprColumn(ti, taskIdColumnName, taskIdSql, JdbcType.VARCHAR);
        taskIdColumn.setLabel(taskIdDisplayName);
        taskIdColumn.setDescription(taskIdDescription);
        ti.addColumn(taskIdColumn);

        // Defines new 'recovery reason' customized column and display name, then sets the value so all entries match data in the 'Imported' row.
        String recoveryReasonColumnName = "recoveryReasonFinal";
        String recoveryReasonDisplayName = "Recovery Reason Final";
        String recoveryReasonDescription = "This column shows the calculated original recovery reason for this specific recovery (the recoveryReason assigned when the recovery was first imported).";
        // Creates SQL script to define what to show in column.
        SQLFragment recoveryReasonSql = new SQLFragment("(SELECT sub.recoveryReason FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn recoveryReasonColumn = new ExprColumn(ti, recoveryReasonColumnName, recoveryReasonSql, JdbcType.VARCHAR);
        recoveryReasonColumn.setLabel(recoveryReasonDisplayName);
        recoveryReasonColumn.setDescription(recoveryReasonDescription);
        ti.addColumn(recoveryReasonColumn);

        // Defines new 'cage final' customized column and display name, then sets the value so all entries match data in the 'Imported' row.
        String cageColumnName = "cageFinal";
        String cageDisplayName = "Cage Final";
        String cageDescription = "This column shows the calculated original cage for this specific recovery (the cage assigned when the recovery was first imported).";
        // Creates SQL script to define what to show in column.
        SQLFragment cageSql = new SQLFragment("(SELECT sub.cage FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn cageColumn = new ExprColumn(ti, cageColumnName, cageSql, JdbcType.VARCHAR);
        recoveryReasonColumn.setLabel(cageDisplayName);
        recoveryReasonColumn.setDescription(cageDescription);
        ti.addColumn(cageColumn);

        // Defines new 'location final' customized column and display name, then sets the value so all entries match data in the 'Imported' row.
        String locationColumnName = "locationFinal";
        String locationDisplayName = "Location Final";
        String locationDescription = "This column shows the calculated original description for this specific recovery (the description assigned when the recovery was first imported).";
        // Creates SQL script to define what to show in column.
        SQLFragment locationSql = new SQLFragment("(SELECT sub.location FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn locationColumn = new ExprColumn(ti, locationColumnName, locationSql, JdbcType.VARCHAR);
        recoveryReasonColumn.setLabel(locationDisplayName);
        recoveryReasonColumn.setDescription(locationDescription);
        ti.addColumn(locationColumn);

        // Defines new 'room final' customized column and display name, then sets the value so all entries match data in the 'Imported' row.
        String roomColumnName = "roomFinal";
        String roomDisplayName = "Room Final";
        String roomDescription = "This column shows the calculated original room for this specific recovery (the room assigned when the recovery was first imported).";
        // Creates SQL script to define what to show in column.
        SQLFragment roomSql = new SQLFragment("(SELECT sub.room FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn roomColumn = new ExprColumn(ti, roomColumnName, roomSql, JdbcType.VARCHAR);
        recoveryReasonColumn.setLabel(roomDisplayName);
        recoveryReasonColumn.setDescription(roomDescription);
        ti.addColumn(roomColumn);





        // Defines new 'group id' customized column and display name, then sets the value so all entries match data in the 'Imported' row.
        String groupIdColumnName = "groupIdFinal";
        String groupIdDisplayName = "Group ID Final";
        String groupIdDescription = "This column shows the calculated original group ID for this specific recovery (the groupID assigned when the first observation was made).";
        // Creates SQL script to define what to show in column.
        SQLFragment groupIdSql = new SQLFragment("(SELECT sub.groupId FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId")
                .append(" ORDER BY sub.created ASC LIMIT 1)");
        // Compiles data and creates the new column to insert.
        ExprColumn groupIdCol = new ExprColumn(ti, groupIdColumnName, groupIdSql, JdbcType.VARCHAR);
        groupIdCol.setLabel(groupIdDisplayName);
        groupIdCol.setDescription(groupIdDescription);
        ti.addColumn(groupIdCol);

        // Defines new 'total recovery time' customized column and display name.
        String totalRecoveryTimeName = "totalRecoveryTime";
        String totalRecoveryTimeDisplayName = "Total Recovery Time";
        String totalRecoveryTimeDescription = "This column shows the calculated total recovery time for this specific recovery.";
        // Creates SQL script to define what to show in column.
        SQLFragment totalRecoveryTimeSql = new SQLFragment("EXTRACT(EPOCH FROM (")
                // End Time: 'Fully Recovered'.
                .append("(SELECT sub.date FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation = 'Fully Recovered' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId) - ")
                // Start Time: First non-'Imported' observation.
                .append("(SELECT MIN(sub.date) FROM ")
                .append(ti.getFromSQL("sub"))
                .append(" WHERE sub.observation != 'Imported' AND sub.recoveryId = ")
                .append(ExprColumn.STR_TABLE_ALIAS)
                .append(".recoveryId)")
                .append(")) / 60");
        // Compiles data and creates the new column.
        ExprColumn totalRecoveryTimeCol = new ExprColumn(ti, totalRecoveryTimeName, totalRecoveryTimeSql, JdbcType.DOUBLE);
        totalRecoveryTimeCol.setLabel(totalRecoveryTimeDisplayName);
        totalRecoveryTimeCol.setDescription(totalRecoveryTimeDescription);
        // Creates a display renderer.
        totalRecoveryTimeCol.setDisplayColumnFactory(colInfo -> new DataColumn(colInfo) {
            @Override
            public @NotNull HtmlString getFormattedHtml(RenderContext ctx) {
                Object value = getValue(ctx);
                if (value == null) return HtmlString.EMPTY_STRING;
                double totalMinutes = ((Number) value).doubleValue();
                long hours = (long) (totalMinutes / 60);
                long minutes = Math.round(totalMinutes % 60);
                // Handle edge case where rounding minutes up hits 60.
                if (minutes == 60) {
                    hours += 1;
                    minutes = 0;
                }
                return HtmlString.of(String.format("%d:%02d", hours, minutes));
            }
        });

        ti.addColumn(totalRecoveryTimeCol);
    }

    private void customizeSessionLogTable(AbstractTableInfo ti) {
        // 1. Defines new customized column and display name.
        String numRecordsColumnName = "numRecords";
        String numRecordsDisplayName = "Number of Records";
        String numRecordsDescription = "This column shows the number of records returned from the current query.";

        // 2. Gets a reference to the wnprc schema's session log.
        UserSchema wnprcSchema = getUserSchema(ti, "wnprc");
        if (wnprcSchema != null) {
            TableInfo ogSessionLog = wnprcSchema.getTable("session_log");
            if (ogSessionLog != null) {
                // 3. Creates SQL script to define what to show in our new column.
                SQLFragment sql = new SQLFragment("(SELECT sub.number_of_records FROM ")
                        .append(ogSessionLog.getFromSQL("sub"))
                        .append(" WHERE sub.rowid = CAST(")
                        .append(ExprColumn.STR_TABLE_ALIAS)
                        .append(".original_row_id AS INTEGER) ORDER BY sub.created ASC LIMIT 1)");

                // 4. Compiles and assigns our new column.
                ExprColumn newCol = new ExprColumn(ti, numRecordsColumnName, sql, JdbcType.INTEGER);
                newCol.setLabel(numRecordsDisplayName);
                newCol.setDescription(numRecordsDescription);
                ti.addColumn(newCol);
            }
        }
    }

    private void customizeBirthTable(AbstractTableInfo ti)
    {
        var cond = ti.getMutableColumn("cond");
        if (cond != null)
        {
            cond.setLabel("Housing Condition");
            UserSchema us = getUserSchema(ti, "ehr_lookups");
            if (us != null)
            {
                cond.setFk(QueryForeignKey.from(us, ti.getContainerFilter())
                        .table("housing_condition_codes")
                        .key("value")
                        .display("title"));
            }
        }

    }

    private void customizeAnimalTable(AbstractTableInfo ds)
    {
        if (ds.getColumn("MHCtyping") != null)
            return;

        UserSchema us = getStudyUserSchema(ds);
        if (us == null){
            return;
        }

        if (ds.getColumn("demographicsMHC") == null)
        {

            //TODO This removes this query from the study.Animals table so that it works on my local server.
            // VERY IMPORTANT TO RE-ENABLE IT WHEN WE DONT NEED IT ANYMORE
           /* BaseColumnInfo col = getWrappedIdCol(us, ds, "MHCtyping", "demographicsMHC");
            col.setLabel("MHC SSP Typing");
            col.setDescription("Summarizes MHC SSP typing results for the common alleles");
            ds.addColumn(col);*/

            BaseColumnInfo col2 = getWrappedIdCol(us, ds, "ViralLoad", "demographicsVL");
            col2.setLabel("Viral Loads");
            col2.setDescription("This field calculates the most recent viral load for this animal");
            ds.addColumn(col2);

            BaseColumnInfo col3 = getWrappedIdCol(us, ds, "ViralStatus", "demographicsViralStatus");
            col3.setLabel("Viral Status");
            col3.setDescription("This calculates the viral status of the animal based on tracking project assignments");
            ds.addColumn(col3);

            BaseColumnInfo col18 = getWrappedIdCol(us, ds, "Virology", "demographicsVirology");
            col18.setLabel("Virology");
            col18.setDescription("This calculates the distinct pathogens listed as positive for this animal from the virology table");
            ds.addColumn(col18);

            BaseColumnInfo col4 = getWrappedIdCol(us, ds, "IrregularObs", "demographicsObs");
            col4.setLabel("Irregular Obs");
            col4.setDescription("Shows any irregular observations from each animal today or yesterday.");
            ds.addColumn(col4);

            BaseColumnInfo col7 = getWrappedIdCol(us, ds, "activeAssignments", "demographicsAssignments");
            col7.setLabel("Assignments - Active");
            col7.setDescription("Contains summaries of the assignments for each animal, including the project numbers, availability codes and a count");
            ds.addColumn(col7);

            BaseColumnInfo col6 = getWrappedIdCol(us, ds, "totalAssignments", "demographicsAssignmentHistory");
            col6.setLabel("Assignments - Total");
            col6.setDescription("Contains summaries of the total assignments this animal has ever had, including the project numbers and a count");
            ds.addColumn(col6);

            BaseColumnInfo col5 = getWrappedIdCol(us, ds, "assignmentSummary", "demographicsAssignmentSummary");
            col5.setLabel("Assignments - Detailed");
            col5.setDescription("Contains more detailed summaries of the active assignments for each animal, including a breakdown between research, breeding, training, etc.");
            ds.addColumn(col5);

            BaseColumnInfo col10 = getWrappedIdCol(us, ds, "DaysAlone", "demographicsDaysAlone");
            col10.setLabel("Days Alone");
            col10.setDescription("Calculates the total number of days each animal has been single housed, if applicable.");
            ds.addColumn(col10);

            BaseColumnInfo bloodCol = getWrappedIdCol(us, ds, "AvailBlood", "demographicsBloodSummary");
            bloodCol.setLabel("Blood Remaining");
            bloodCol.setDescription("Calculates the total blood draw and remaining, which is determine by weight and blood drawn in the past 30 days.");
            ds.addColumn(bloodCol);

            BaseColumnInfo col17 = getWrappedIdCol(us, ds, "MostRecentTB", "demographicsMostRecentTBDate");
            col17.setLabel("TB Tests");
            col17.setDescription("Calculates the most recent TB date for this animal, time since TB and the last eye TB tested");
            ds.addColumn(col17);

            BaseColumnInfo col16 = getWrappedIdCol(us, ds, "Surgery", "demographicsSurgery");
            col16.setLabel("Surgical History");
            col16.setDescription("Calculates whether this animal has ever had any surgery or a surgery flagged as major");
            ds.addColumn(col16);

            BaseColumnInfo col19 = getWrappedIdCol(us, ds, "CurrentBehavior", "CurrentBehaviorNotes");
            col19.setLabel("Behavior - Current");
            col19.setDescription("This calculates the current behavior(s) for the animal, based on the behavior abstract table");
            ds.addColumn(col19);

            BaseColumnInfo col20 = getWrappedIdCol(us, ds, "PrimateId", "demographicsPrimateId");
            col20.setLabel("PrimateId");
            col20.setDescription("Unique PrimateID column to be shared across all datasets");
            ds.addColumn(col20);

            BaseColumnInfo col21 = getWrappedIdCol(us, ds, "mostRecentWaterCondition", "demographicsMostRecentWaterCondition" );
            col21.setLabel("Most Recent Water Condition");
            col21.setDescription("Most Recent Water condition for animals in Water restricted protocols");
            ds.addColumn(col21);
        }

        if (ds.getColumn("totalOffspring") == null)
        {
            BaseColumnInfo col15 = getWrappedIdCol(us, ds, "totalOffspring", "demographicsTotalOffspring");
            col15.setLabel("Number of Offspring");
            col15.setDescription("Shows the total offspring of each animal");
            ds.addColumn(col15);
        }
    }

    private void customizeDemographicsTable(AbstractTableInfo table)
    {
        UserSchema us = getStudyUserSchema(table);
        if (us == null){
            return;
        }

        if (table.getColumn("Feeding") == null)
        {
            BaseColumnInfo col = getWrappedIdCol(us, table, "Feeding", "demographicsMostRecentFeeding");
            col.setLabel("Feeding");
            col.setDescription("Shows most recent feeding type and chow conversion.");
            table.addColumn(col);
        }

        if (table.getColumn("mostRecentAlopeciaScore") == null)
        {
            String mostRecentAlopeciaScore = "mostRecentAlopeciaScore";
            TableInfo alopecia = getRealTableForDataset(table, "alopecia");
            if (null != alopecia)
            {
                String theQuery = "( " +
                        "(SELECT " +
                        "a.score as score " +
                        "FROM studydataset." + alopecia.getName() + " a " +
                        "WHERE a.score is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid  ORDER by a.date DESC LIMIT 1)  " +
                        ")";

                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, mostRecentAlopeciaScore, sql, JdbcType.VARCHAR);
                newCol.setLabel("Alopecia Score");
                newCol.setDescription("Calculates the most recent alopecia score for each animal");
                newCol.setURL(StringExpressionFactory.create("query-executeQuery.view?schemaName=ehr_lookups&query.queryName=alopecia_scores"));
                table.addColumn(newCol);
            }
        }

        if (table.getColumn("mostRecentBodyConditionScore") == null)
        {
            String mostRecentBodyConditionScore = "mostRecentBodyConditionScore";
            TableInfo bcs = getRealTableForDataset(table, "bcs");
            if (null != bcs)
            {
                String theQuery = "( " +
                        "(SELECT " +
                        "a.score as score " +
                        "FROM studydataset." + bcs.getName() + " a " +
                        "WHERE a.score is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid  ORDER by a.date DESC LIMIT 1)  " +
                        ")";

                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, mostRecentBodyConditionScore, sql, JdbcType.VARCHAR);
                newCol.setURL(StringExpressionFactory.create("query-executeQuery.view?schemaName=ehr_lookups&query.queryName=body_condition_scores"));
                newCol.setLabel("Most Recent BCS");
                newCol.setDescription("Returns the participant's most recent body condition score");
                table.addColumn(newCol);
            }
        }
        if (table.getColumn("necropsyAbstractNotes") == null)
        {
            BaseColumnInfo col = getWrappedIdCol(us, table, "necropsyAbstractNotes", "demographicsNecropsyAbstractNotes");
            col.setLabel("Necropsy Abstract Notes");
            col.setDescription("Returns the participant's necropsy abstract remarks and projects");
            table.addColumn(col);
        }
        if (table.getColumn("origin") == null)
        {
            String origin = "origin";
            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo arrival = getRealTableForDataset(table, "arrival");
            if (null != birth && null != arrival)
            {
                // Here we want a union of the birth and arrival tables to get the origin of the animal
                String arrivalAndBirthUnion = "( " +
                        "SELECT " +
                        "a.source as source, " +
                        "a.date as date," +
                        "a.participantid as participantid " +
                        "FROM studydataset." + arrival.getName() + " a " +

                        "WHERE a.source is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +

                        "UNION ALL " +

                        "SELECT " +
                        "b.origin as source," +
                        "b.date as date," +
                        "b.participantid as participantid " +
                        "FROM studydataset." + birth.getName() + " b " +

                        "WHERE b.origin is not null and b.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        ")";

                String theQuery = "(" +
                        "SELECT source FROM " + arrivalAndBirthUnion + " w ORDER BY w.date DESC LIMIT 1" +
                        ")";


                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, origin, sql, JdbcType.VARCHAR);
                //String url = "query-detailsQueryRow.view?schemaName=ehr_lookups&query.queryName=source&code=${origin}";

                //newCol.setURL(StringExpressionFactory.createURL(url));
                newCol.setLabel("Source/Vendor");
                newCol.setDescription("Returns the animal's original source from an arrival or birth record.");
                UserSchema ehrLookupsSchema = getUserSchema(table, "ehr_lookups");
                newCol.setFk(new QueryForeignKey(ehrLookupsSchema, null, "source", "code", "meaning"));
                newCol.setURL(StringExpressionFactory.create("query-detailsQueryRow.view?schemaName=ehr_lookups&query.queryName=source&code=${origin}"));
                table.addColumn(newCol);
            }
        }

        // Here we want a custom query since the getWrappedIdCol model did not work for us for the following requirements:
        // 1. Show the geographic origin if the query is able to calculate it.
        // 2. Show blank (and not the broken lookup with the id inside of <angle brackets>) if we don't have the info.
        // 3. Have the text be a link when we have a value to show.
        if (table.getColumn("geographic_origin") == null)
        {
            String geographicOrigin = "geographic_origin";

            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo arrival = getRealTableForDataset(table, "arrival");

            if (null != birth && null != arrival)
            {
                // Here we want a union of the birth and arrival tables to get the geographic origin of the animal
                String arrivalAndBirthUnion = "( " +
                        "SELECT " +
                        "a.geographic_origin as origin, " +
                        "a.date as date," +
                        "a.participantid as participantid " +
                        "FROM studydataset." + arrival.getName() + " a " +

                        "WHERE a.geographic_origin is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +

                        "UNION ALL " +

                        "SELECT " +
                        "b.origin as origin," +
                        "b.date as date," +
                        "b.participantid as participantid " +
                        "FROM studydataset." + birth.getName() + " b " +

                        "WHERE b.origin is not null and b.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        ")";

                String theQuery = "(" +
                        "SELECT " +
                        "CASE WHEN origin = 'cen'" +
                        "THEN 'domestic' " +
                        "ELSE origin " +
                        "END AS geographic_origin " +
                        "FROM " + arrivalAndBirthUnion + " w ORDER BY w.date ASC LIMIT 1" +
                        ")";


                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, geographicOrigin, sql, JdbcType.VARCHAR);
                String url = "query-detailsQueryRow.view?schemaName=ehr_lookups&query.queryName=geographic_origins&meaning=${geographic_origin}";
                newCol.setURL(StringExpressionFactory.createURL(url));
                newCol.setLabel("Geographic Origin");
                newCol.setDescription("This column is the geographic origin");
                table.addColumn(newCol);
            }
        }
        if (table.getColumn("ancestry") == null)
        {
            String ancestry = "ancestry";
            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo arrival = getRealTableForDataset(table, "arrival");

            // Here we want a union of the birth and arrival tables to get the ancestry of the animal
            if (null != birth && null != arrival)
            {
                String arrivalAndBirthUnion = "( " +
                        "SELECT " +
                        "a.ancestry as ancestry, " +
                        "a.date as date," +
                        "a.participantid as participantid " +
                        "FROM studydataset." + arrival.getName() + " a " +

                        "WHERE a.ancestry is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +

                        "UNION ALL " +

                        "SELECT " +
                        "b.ancestry as ancestry," +
                        "b.date as date," +
                        "b.participantid as participantid " +
                        "FROM studydataset." + birth.getName() + " b " +

                        "WHERE b.ancestry is not null and b.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        ")";

                String theQuery = "(" +
                        "SELECT ancestry FROM " + arrivalAndBirthUnion + " w ORDER BY w.date ASC LIMIT 1" +
                        ")";


                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, ancestry, sql, JdbcType.VARCHAR);
                newCol.setLabel("Ancestry");
                newCol.setDescription("Returns the animal's ancestry.");
                UserSchema ehrLookupsSchema = getUserSchema(table, "ehr_lookups");
                newCol.setFk(new QueryForeignKey(ehrLookupsSchema, null, "ancestry", "rowid", "value"));
                newCol.setURL(StringExpressionFactory.create("query-detailsQueryRow.view?schemaName=ehr_lookups&query.queryName=source&code=${ancestry}"));
                table.addColumn(newCol);
            }
        }
        if (table.getColumn("birth") == null)
        {
            String birthColumn = "birth";
            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo arrival = getRealTableForDataset(table, "arrival");

            if (null != birth && null != arrival)
            {
                // Here we want a union of the birth and arrival tables to get the ancestry of the animal
                String arrivalAndBirthUnion = "( " +
                        "SELECT " +
                        "a.birth as birth, " +
                        "a.participantid as participantid, " +
                        "a.modified as modified " +
                        "FROM studydataset." + arrival.getName() + " a " +

                        "WHERE a.birth is not null and a.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +

                        "UNION ALL " +

                        "SELECT " +
                        "b.date as birth," +
                        "b.participantid as participantid, " +
                        "b.modified as modified " +
                        "FROM studydataset." + birth.getName() + " b " +

                        "WHERE b.date is not null and b.participantid=" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        ")";

                String theQuery = "(" +
                        "SELECT birth FROM " + arrivalAndBirthUnion + " w ORDER BY w.modified DESC LIMIT 1" +
                        ")";


                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, birthColumn, sql, JdbcType.DATE);
                newCol.setLabel("Birth");
                newCol.setDescription("Returns the animal's birth date.");
                //newCol.setURL(StringExpressionFactory.create("query-executeQuery.view?schemaName=study&query.queryName=Birth&query.Id~eq={id}"));
                table.addColumn(newCol);
            }
        }
        if (table.getColumn("vendor_id") == null)
        {
            String vendorIdColumn = "vendor_id";
            TableInfo arrival = getRealTableForDataset(table, "arrival");

            if (null != arrival)
            {
                String theQuery = "(" +
                        "SELECT vendor_id FROM studydataset." + arrival.getName() + " w where w.participantid="
                        + ExprColumn.STR_TABLE_ALIAS + ".participantid and w.vendor_id is not null LIMIT 1" +
                        ")";

                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, vendorIdColumn, sql, JdbcType.VARCHAR);
                newCol.setLabel("Vendor ID");
                newCol.setDescription("Returns the animal's original vendor id.");
                table.addColumn(newCol);
            }
        }

        if (table.getColumn("sire") == null)
        {
            String sire_new = "sire";
            TableInfo arrival = getRealTableForDataset(table, "arrival");
            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo demographics = getRealTableForDataset(table, "demographics");

            if (null != arrival && null != birth && null != demographics)
            {
                // For the given demographic animal id, it checks the arrival records to see if there is a matching sire
                //  which is the actual vendor ID of an animal that arrived at the center, and it uses that animal's id as the sire as long as the species between the two are the same
                //  if that is not the case, it will fall back on the arrival and birth records, and if still no sire found in arrival or births,
                //  we fall back on the "old" data in the demographic table, called sire_old
                String arrivalAndBirthQuery = "( " +
                        "SELECT " +
                        "COALESCE ( " +
                        "(SELECT " +
                        "a.participantid as sire " +
                        "FROM " +
                        "studydataset." + arrival.getName() + " a, studydataset." + arrival.getName() + " b " +
                        " WHERE " +
                        " b.participantid = " + ExprColumn.STR_TABLE_ALIAS + ".participantid AND lower(a.vendor_id) = lower(b.sire) AND lower(a.vendor_id) != lower(a.participantid) " +
                        " AND (SELECT x.species from studydataset." + demographics.getName() + " x WHERE x.participantid = a.participantid) =  " +
                        " (SELECT y.species from studydataset." + demographics.getName() + " y WHERE y.participantid = " + ExprColumn.STR_TABLE_ALIAS + ".participantid) " +
                        "ORDER BY " +
                        "b.modified DESC " +
                        "LIMIT 1), " +

                        "(SELECT " +
                        "sire " +
                        "FROM " +
                        "studydataset." + arrival.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        "ORDER BY " +
                        "modified DESC " +
                        "LIMIT 1), " +

                        "(SELECT " +
                        "sire " +
                        "FROM " +
                        "studydataset." + birth.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        "ORDER BY " +
                        "modified DESC" +
                        " LIMIT 1), " +

                        "(SELECT " +
                        "sire_old " +
                        "FROM " +
                        "studydataset." + demographics.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        " LIMIT 1) " +
                        ") AS sire " +
                        ")";
                SQLFragment sql = new SQLFragment(arrivalAndBirthQuery);
                ExprColumn newCol = new ExprColumn(table, sire_new, sql, JdbcType.VARCHAR);
                newCol.setLabel("Sire");
                newCol.setDescription("This is a calculated column that first checks arrival records and swaps out for the " +
                        "'real' animal id if a matching vendor id was found and the species of the animals are matching, " +
                        "if not found it will use whatever is in the " +
                        "arrival record, if not found, it then checks birth records, and if no sire is found there, it " +
                        "then finally uses the historic demographic text field called 'sire_old' as the sire.");
                table.addColumn(newCol);
            }
        }
        if (table.getColumn("dam") == null)
        {
            String dam_new = "dam";
            TableInfo arrival = getRealTableForDataset(table, "arrival");
            TableInfo birth = getRealTableForDataset(table, "birth");
            TableInfo demographics = getRealTableForDataset(table, "demographics");

            if (null != arrival && null != birth && null != demographics)
            {
                // Here we want a union of the birth and arrival tables to get the dam of the animal
                // For the given demographic animal id, it checks the arrival records to see if there is a matching dam
                //  which is the actual vendor ID of an animal that arrived at the center, and it uses that animal's id as the dam, as long as the species between the two are the same
                //  if that is not the case, it will fall back on the arrival and birth records, and if still no dam found in arrival or births,
                //  we fall back on the "old" data in the demographic table, called dam_old
                String arrivalAndBirthQuery = "( " +
                        "SELECT " +
                        "COALESCE ( " +
                        "(SELECT " +
                        "a.participantid as dam " +
                        "FROM " +
                        "studydataset." + arrival.getName() + " a, studydataset." + arrival.getName() + " b " +
                        " WHERE " +
                        " b.participantid = " + ExprColumn.STR_TABLE_ALIAS + ".participantid AND lower(a.vendor_id) = lower(b.dam) AND lower(a.vendor_id) != lower(a.participantid) " +
                        " AND (SELECT x.species from studydataset." + demographics.getName() + " x WHERE x.participantid = a.participantid) =  " +
                        " (SELECT y.species from studydataset." + demographics.getName() + " y WHERE y.participantid = " + ExprColumn.STR_TABLE_ALIAS + ".participantid) " +
                        "ORDER BY " +
                        "b.modified DESC " +
                        "LIMIT 1), " +

                        "(SELECT " +
                        "dam " +
                        "FROM " +
                        "studydataset." + arrival.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        "ORDER BY " +
                        "modified DESC " +
                        "LIMIT 1), " +

                        "(SELECT " +
                        "dam " +
                        "FROM " +
                        "studydataset." + birth.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        "ORDER BY " +
                        "modified DESC" +
                        " LIMIT 1), " +

                        "(SELECT " +
                        "dam_old " +
                        "FROM " +
                        "studydataset." + demographics.getName() +
                        " WHERE " +
                        "participantid =" + ExprColumn.STR_TABLE_ALIAS + ".participantid " +
                        " LIMIT 1) " +
                        ") AS dam " +
                        ")";

                SQLFragment sql = new SQLFragment(arrivalAndBirthQuery);
                ExprColumn newCol = new ExprColumn(table, dam_new, sql, JdbcType.VARCHAR);
                newCol.setLabel("Dam");
                newCol.setDescription("This is a calculated column that first checks arrival records and swaps out for the " +
                        "'real' animal id if a matching vendor id was found and the species of the animals are matching, " +
                        "if not found it will use whatever is in the " +
                        "arrival record, if not found, it then checks birth records, and if no dam is found there, it " +
                        "then finally uses the historic demographic text field called 'dam_old' as the dam.");
                table.addColumn(newCol);
            }
        }

        if (table.getColumn("mgapIds") == null)
        {
            String mgapIds = "mgapIds";

            String theQuery  = "((" +
                    "SELECT " +
                    "STRING_AGG(DISTINCT m.mgap_id, ',') AS mgapIds " +
                    "FROM wnprc.mgap_sequence_datasets m " +
                    "WHERE LOWER(m.parsed_id) = LOWER(" + ExprColumn.STR_TABLE_ALIAS + ".participantid)" +
                    "))";

            SQLFragment sql = new SQLFragment(theQuery);

            ExprColumn newCol = new ExprColumn(table, mgapIds, sql, JdbcType.VARCHAR);
            newCol.setLabel("mGAP Id(s)");
            newCol.setDescription("Shows an animal's mGAP Id(s) and links to the animal in mGAP (if available)");
            newCol.setURL(StringExpressionFactory.create("https://mgap.ohsu.edu/mgap/mGAP/genomeBrowser.view?sampleFilters=mgap:${mgapIds}"));

            table.addColumn(newCol);
        }

        if (table.getColumn("mgapSequenceTypes") == null)
        {
            String mgapSequenceTypes = "mgapSequenceTypes";

            String theQuery  = "((" +
                    "SELECT " +
                    "STRING_AGG(DISTINCT m.sequence_type, ', ') AS mgapSequenceTypes " +
                    "FROM wnprc.mgap_sequence_datasets m " +
                    "WHERE LOWER(m.parsed_id) = LOWER(" + ExprColumn.STR_TABLE_ALIAS + ".participantid)" +
                    "))";

            SQLFragment sql = new SQLFragment(theQuery);

            ExprColumn newCol = new ExprColumn(table, mgapSequenceTypes, sql, JdbcType.VARCHAR);
            newCol.setLabel("mGAP Sequence Type(s)");
            newCol.setDescription("Shows the available Sequence Type(s) for this animal in mGAP");

            table.addColumn(newCol);
        }
    }

    private TableInfo getRealTableForDataset(AbstractTableInfo ti, String name)
    {
        Container ehrContainer = EHRService.get().getEHRStudyContainer(ti.getUserSchema().getContainer());
        if (ehrContainer == null)
            return null;

        Dataset ds;
        Study s = StudyService.get().getStudy(ehrContainer);
        if (s == null)
            return null;

        ds = s.getDatasetByName(name);
        if (ds == null)
        {
            // NOTE: this seems to happen during study import on TeamCity.  It does not seem to happen during normal operation
            _log.info("A dataset was requested that does not exist: " + name + " in container: " + ehrContainer.getPath());
            StringBuilder sb = new StringBuilder();
            for (Dataset d : s.getDatasets())
            {
                sb.append(d.getName() + ", ");
            }
            _log.info("datasets present: " + sb.toString());

            return null;
        }
        else
        {
            return StorageProvisioner.createTableInfo(ds.getDomain());
        }
    }

    private void customizeProtocolTable(AbstractTableInfo table)
    {
        BaseColumnInfo protocolCol = (BaseColumnInfo) table.getColumn("protocol");
        if (protocolCol != null && table.getColumn("pdf") == null)
        {
            var col = table.addColumn(new WrappedColumn(protocolCol, "pdf"));
            col.setLabel("PDF");
            col.setURL(StringExpressionFactory.create("/query/WNPRC/WNPRC_Units/Animal_Services/Compliance_Training/Private/Protocol_PDFs/executeQuery.view?schemaName=lists&query.queryName=ProtocolPDFs&query.protocol~eq=${pdf}", true));
        }

        if (table.getColumn("totalProjects") == null)
        {
            UserSchema us = getUserSchema(table, "ehr");
            if (us != null)
            {
                var col2 = table.addColumn(new WrappedColumn(protocolCol, "totalProjects"));
                col2.setLabel("Total Projects");
                col2.setUserEditable(false);
                col2.setIsUnselectable(true);
                col2.setFk(QueryForeignKey.from(us, table.getContainerFilter())
                        .table("protocolTotalProjects")
                        .key("protocol")
                        .display("protocol"));
            }
        }
                //TODO: Make this work with an Ext UI that  does not over write the values
               /* ColumnInfo contactsColumn = table.getColumn("contacts");
                contactsColumn.setDisplayColumnFactory(new DisplayColumnFactory()
                {
                    @Override
                    public DisplayColumn createRenderer(ColumnInfo colInfo)
                    {
                        return new ContactsColumn(colInfo);
                    }
                });*/
        if (table.getColumn("expirationDate") == null)
        {
            UserSchema us = getUserSchema(table, "ehr");
            if (us != null)
            {
                BaseColumnInfo col2 = (BaseColumnInfo) table.addColumn(new WrappedColumn(protocolCol, "expirationDate"));
                col2.setLabel("Expiration Date");
                col2.setUserEditable(false);
                col2.setIsUnselectable(true);
                col2.setFk(new QueryForeignKey(us, null, "protocolExpirationDate", "protocol", "protocol"));
            }
        }

        if (table.getColumn("countsBySpecies") == null)
        {
            UserSchema us = getUserSchema(table, "ehr");
            if (us != null)
            {
                BaseColumnInfo col2 = (BaseColumnInfo) table.addColumn(new WrappedColumn(protocolCol, "countsBySpecies"));
                col2.setLabel("Max Animals Per Species");
                col2.setUserEditable(false);
                col2.setIsUnselectable(true);
                col2.setFk(new QueryForeignKey(us, null, "protocolCountsBySpecies", "protocol", "protocol"));
            }
        }


    }

    private void customizeBreedingEncountersTable(AbstractTableInfo ti)
    {
        customizeSireIdColumn(ti);
    }

    private void customizePregnanciesTable(AbstractTableInfo ti) {
        customizeSireIdColumn(ti);
    }

    private void customizeHousingTable(AbstractTableInfo ti) {
        customizeReasonForMoveColumn(ti);
    }

    private void customizeSireIdColumn(AbstractTableInfo ti) {
        BaseColumnInfo sireid = (BaseColumnInfo) ti.getColumn("sireid");
        if (sireid != null)
        {
            UserSchema us = getUserSchema(ti, "study");
            if (us != null)
            {
                sireid.setDisplayColumnFactory(colInfo -> new DataColumn(colInfo){

                    @Override
                    public void renderGridCellContents(RenderContext ctx, HtmlWriter out)
                    {
                        ActionURL url = new ActionURL("ehr", "participantView.view", us.getContainer());
                        String joinedIds = (String)ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "sireid"));
                        if (joinedIds != null)
                        {
                            String[] ids = joinedIds.split(",");
                            for (int i = 0; i < ids.length; i++)
                            {
                                String id = ids[i];
                                url.replaceParameter("participantId", id);
                                out.write(LinkBuilder.simpleLink(id, url));
                                if (i + 1 < ids.length)
                                {
                                    out.write(", ");
                                }
                            }
                        }
                    }

                    @Override
                    public Object getDisplayValue(RenderContext ctx)
                    {
                        return ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "sireid"));
                    }
                });
            }
        }
    }

    private void customizeReasonForMoveColumn(AbstractTableInfo ti) {
        BaseColumnInfo reason = (BaseColumnInfo)ti.getColumn("reason");
        if (reason != null)
        {
            UserSchema us = getUserSchema(ti, "study");
            if (us != null)
            {
                reason.setDisplayColumnFactory(colInfo -> new DataColumn(colInfo){

                    @Override
                    public void renderGridCellContents(RenderContext ctx, HtmlWriter out)
                    {
                        ActionURL url = new ActionURL("query", "recordDetails.view", us.getContainer());
                        String joinedReasons = (String)ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "reason"));
                        if (joinedReasons != null)
                        {
                            String[] reasons = joinedReasons.split(",");
                            url.addParameter("schemaName", "ehr_lookups");
                            url.addParameter("query.queryName", "housing_reason");
                            url.addParameter("keyField", "value");

                            for (int i = 0; i < reasons.length; i++)
                            {
                                String reasonForMoveValue = reasons[i];
                                SimplerFilter filter = new SimplerFilter("set_name", CompareType.EQUAL, "housing_reason").addCondition("value", CompareType.EQUAL, reasonForMoveValue);
                                DbSchema schema = DbSchema.get("ehr_lookups", DbSchemaType.Module);
                                TableInfo ti = schema.getTable("lookups");
                                TableSelector ts = new TableSelector(ti, filter, null);
                                String reasonForMoveTitle;
                                if (ts.getMap() != null && ts.getMap().get("title") != null)
                                {
                                    reasonForMoveTitle = (String) ts.getMap().get("title");
                                    url.replaceParameter("key", reasonForMoveValue);
                                    out.write(LinkBuilder.simpleLink(reasonForMoveTitle, url));
                                }
                                else
                                {
                                    out.write("<" + reasonForMoveValue + ">");
                                }
                                if (i + 1 < reasons.length)
                                {
                                    out.write(", ");
                                }
                            }
                        }
                    }

                    @Override
                    public Object getDisplayValue(RenderContext ctx)
                    {
                        return ctx.get(new FieldKey(getBoundColumn().getFieldKey().getParent(), "reason"));
                    }
                });
            }
        }
    }

    public static class AnimalIdsToOfferColumn extends DataColumn {
        public AnimalIdsToOfferColumn(ColumnInfo colInfo) {
            super(colInfo);
        }

        @Override
        public Object getValue(RenderContext ctx) {
            return super.getValue(ctx);
        }

    }

    public static class InternalThreadIdColumn extends DataColumn {
        public InternalThreadIdColumn(ColumnInfo colInfo) {
            super(colInfo);
        }

        @Override
        public Object getValue(RenderContext ctx) {
            return super.getValue(ctx);
        }
        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            String link;
            link = "<a href='" +
                    ctx.getViewContext().getContextPath() +
                    "/announcements/WNPRC/WNPRC_Units/Animal_Services/Assigns/Private/thread.view?rowId=" +
                    ctx.get("internalthreadrowid").toString() +
                    "&update=1&returnUrl=" +
                    ctx.getViewContext().getContextPath() +
                    "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view%3F'>" +
                    ctx.get("internalthreadrowid").toString() +
                    "</a>";
            return HtmlString.unsafe(link);
        }

    }
    public static class ExternalThreadIdColumn extends DataColumn {
        public ExternalThreadIdColumn(ColumnInfo colInfo) {
            super(colInfo);
        }

        @Override
        public Object getValue(RenderContext ctx) {
            return super.getValue(ctx);
        }
        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            String link;
            link = "<a href='" +
                    ctx.getViewContext().getContextPath() +
                    "/announcements/WNPRC/WNPRC_Units/Animal_Services/Assigns/Restricted/thread.view?rowId=" +
                    ctx.get("externalthreadrowid").toString() +
                    "&update=1&returnUrl=" +
                    ctx.getViewContext().getContextPath() +
                    "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view%3F'>" +
                    ctx.get("externalthreadrowid").toString() +
                    "</a>";
            return HtmlString.unsafe(link);
        }

    }

    public static class AnimalIdsToOfferColumnQCStateConditional extends DataColumn {
        private final User _currentUser;
        public AnimalIdsToOfferColumnQCStateConditional(ColumnInfo colInfo, User currentUser) {
            super(colInfo);
            _currentUser = currentUser;
        }

        @Override
        public void renderGridCellContents(RenderContext ctx, HtmlWriter out)
        {
            if (!"Request: Pending".equals(ctx.get("QCState$Label")) && _currentUser.getUserId() == (Integer) ctx.get("createdBy"))
                super.renderGridCellContents(ctx, out);
        }
    }
    public static class InternalThreadRowIdQCStateConditional extends DataColumn {
        private User _currentUser;
        public InternalThreadRowIdQCStateConditional(ColumnInfo colInfo, User currentUser) {
            super(colInfo);
            _currentUser = currentUser;
        }


        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            String link;
            link = "<a href='" +
                    ctx.getViewContext().getContextPath() +
                    "/announcements/WNPRC/WNPRC_Units/Animal_Services/Assigns/Private/thread.view?rowId=" +
                    ctx.get("internalthreadrowid").toString() +
                    "&update=1&returnUrl=" +
                    ctx.getViewContext().getContextPath() +
                    "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view%3F'>" +
                    ctx.get("internalthreadrowid").toString() +
                    "</a>";
            return HtmlString.unsafe(link);
        }
    }
    public static class ExternalThreadRowIdQCStateConditional extends DataColumn {
        private User _currentUser;
        public ExternalThreadRowIdQCStateConditional(ColumnInfo colInfo, User currentUser) {
            super(colInfo);
            _currentUser = currentUser;
        }


        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            String link;
            link = "<a href='" +
                    ctx.getViewContext().getContextPath() +
                    "/announcements/WNPRC/WNPRC_Units/Animal_Services/Assigns/Restricted/thread.view?rowId=" +
                    ctx.get("externalthreadrowid").toString() +
                    "&update=1&returnUrl=" +
                    ctx.getViewContext().getContextPath() +
                    "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view%3F'>" +
                    ctx.get("externalthreadrowid").toString() +
                    "</a>";
            return HtmlString.unsafe(link);
        }
    }

    public static class AnimalRequestsEditLinkConditional extends DataColumn
    {
        private User _currentUser;

        public AnimalRequestsEditLinkConditional(ColumnInfo colInfo, User currentUser)
        {
            super(colInfo);
            _currentUser = currentUser;
        }

        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
            {
                String edit;
                if (_currentUser.getUserId() == (Integer) ctx.get("createdBy"))
                {
                    edit = "<a class='fa fa-pencil lk-dr-action-icon' style='opacity: 1' href='" +
                            ctx.getViewContext().getContextPath() +
                            "/ehr/WNPRC/EHR/manageRecord.view?schemaName=wnprc&queryName=animal_requests&viewName=Animal%20Request&title=Animal%20Request&keyField=rowid&key=" +
                            ctx.get("rowid").toString() +
                            "&update=1&returnUrl=" +
                            ctx.getViewContext().getContextPath() +
                            "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view#topTab:AnimalRequestsTab'></a>";
                }
                else {
                    edit = "";
                }
                return HtmlString.unsafe(edit);
            }


    }

    public static class AnimalRequestsEditLinkShow extends DataColumn {
        public AnimalRequestsEditLinkShow(ColumnInfo colInfo) {
            super(colInfo);
        }

        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            String edit;
            edit = "<a class='fa fa-pencil lk-dr-action-icon' style='opacity: 1' href='" +
                    ctx.getViewContext().getContextPath() +
                    "/ehr/WNPRC/EHR/manageRecord.view?schemaName=wnprc&queryName=animal_requests&viewName=Animal%20Request&title=Animal%20Request&keyField=rowid&key=" +
                    ctx.get("rowid").toString() +
                    "&update=1&returnUrl=" +
                    ctx.getViewContext().getContextPath() +
                    "%2Fwnprc_ehr%2FWNPRC%2FEHR%2FdataEntry.view#topTab:AnimalRequestsTab'></a>";
            return HtmlString.unsafe(edit);
        }
    }

    public static class AnimalReportLink extends DataColumn {
        public AnimalReportLink(ColumnInfo colInfo) {
            super(colInfo);
        }

        @Override
        public Object getValue(RenderContext ctx) {
            return super.getValue(ctx);
        }
    }

    public static class AnimalReportLinkQCStateConditional extends DataColumn {
        private User _currentUser;
        public AnimalReportLinkQCStateConditional(ColumnInfo colInfo, User currentUser) {
            super(colInfo);
            _currentUser = currentUser;
        }

        @Override
        public Object getValue(RenderContext ctx)
        {
            if ("Request: Pending".equals(ctx.get("QCState$Label")))
            {
                return "";
            }
            else if (_currentUser.getUserId() == (Integer) ctx.get("createdBy"))
            {
                return super.getValue(ctx);
            }
            else
            {
                return "";
            }
        }
        @Override
        public Object getDisplayValue(RenderContext ctx)
        {
            if ("Request: Pending".equals(ctx.get("QCState$Label")))
            {
                return "";
            }
            else if (_currentUser.getUserId() == (Integer) ctx.get("createdBy"))
            {
                return super.getDisplayValue(ctx);
            }
            else
            {
                return "";
            }
        }
        @Override
        public @NotNull HtmlString getFormattedHtml(RenderContext ctx)
        {
            HtmlStringBuilder emptyString = HtmlStringBuilder.of();
            if ("Request: Pending".equals(ctx.get("QCState$Label")))
            {
                return emptyString.getHtmlString();
            }
            else if (_currentUser.getUserId() == (Integer) ctx.get("createdBy"))
            {
                return super.getFormattedHtml(ctx);
            }
            else
            {
                return emptyString.getHtmlString();
            }
        }

    }

    private void customizeAnimalRequestsTable(AbstractTableInfo table)
    {

        UserSchema us = getStudyUserSchema(table);
        if (us == null)
        {
            return;
        }
        User currentUser = us.getUser();

        //Nail down individual fields for editing, unless user has permission
        List<String> readOnlyFields = new ArrayList<>();
        readOnlyFields.add("QCState");
        readOnlyFields.add("dateapprovedordenied");
        readOnlyFields.add("animalsorigin");
        readOnlyFields.add("dateordered");
        readOnlyFields.add("datearrival");
        for (String item : readOnlyFields)
        {
            if (table.getColumn(item) != null)
            {
                BaseColumnInfo col = (BaseColumnInfo) table.getColumn(item);
                if (!us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsEditPermission.class) && !us.getContainer().hasPermission(currentUser, AdminPermission.class))
                {
                    col.setReadOnly(true);
                }
            }
        }


        if (table.getColumn("edit") == null){

            String edit = "edit";

            String theQuery  = "( " +
                    "(SELECT 'edit')" +
                    ")";

            SQLFragment sql = new SQLFragment(theQuery);

            ExprColumn newCol = new ExprColumn(table, edit, sql, JdbcType.VARCHAR);
            String url = "/ehr/WNPRC/EHR/manageRecord.view?schemaName=wnprc&queryName=animal_requests&viewName=Animal%20Request&title=Animal%20Request&keyField=rowid&key=${rowid}";
            newCol.setURL(StringExpressionFactory.createURL(url));
            table.addColumn(newCol);
            newCol.setDisplayColumnFactory(new DisplayColumnFactory()
            {

                @Override
                public DisplayColumn createRenderer(ColumnInfo colInfo)
                {
                    if (us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsEditPermission.class) || us.getContainer().hasPermission(currentUser, AdminPermission.class))
                    {
                        return new AnimalRequestsEditLinkShow(colInfo);
                    }
                    else
                    {
                        return new AnimalRequestsEditLinkConditional(colInfo, currentUser);
                    }
                }
            });
        }

        //re-render animalidsoffer column
        if (table.getColumn("animalidstooffer") != null)
        {
            BaseColumnInfo col = (BaseColumnInfo) table.getColumn("animalidstooffer");
            col.setLabel("Animal Ids");
            if (us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsViewPermission.class) || us.getContainer().hasPermission(currentUser, AdminPermission.class)){
                col.setDisplayColumnFactory(colInfo -> new AnimalIdsToOfferColumn(colInfo));
            }
            else{
                col.setHidden(true);
                col.setDisplayColumnFactory(colInfo -> new AnimalIdsToOfferColumnQCStateConditional(colInfo, currentUser));
            }
        }

        //re-render internalthreadrowid column
        if (table.getColumn("internalthreadrowid") != null)
        {
            BaseColumnInfo col = (BaseColumnInfo) table.getColumn("internalthreadrowid");
            if (us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsViewPermission.class) || us.getContainer().hasPermission(currentUser, AdminPermission.class)){
                col.setDisplayColumnFactory(colInfo -> new InternalThreadIdColumn(colInfo));
            }
            else{
                col.setDisplayColumnFactory(colInfo -> new InternalThreadRowIdQCStateConditional(colInfo, currentUser));
            }
        }
        //re-render internalthreadrowid column
        if (table.getColumn("externalthreadrowid") != null)
        {
            BaseColumnInfo col = (BaseColumnInfo) table.getColumn("externalthreadrowid");
            if (us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsViewPermission.class) || us.getContainer().hasPermission(currentUser, AdminPermission.class)){
                col.setDisplayColumnFactory(colInfo -> new ExternalThreadIdColumn(colInfo));
            }
            else{
                col.setDisplayColumnFactory(colInfo -> new ExternalThreadRowIdQCStateConditional(colInfo, currentUser));
            }
        }

        //create animal history report link from a set of animal ids
        if (table.getColumn("animal_history_link") == null)
        {
            String animal_history_link = "animal_history_link";

                String theQuery  = "( " +
                        "(SELECT " +
                        " CASE WHEN a.animalidstooffer is not null " +
                        "THEN 'Report Link' " +
                        "ELSE '' " +
                        " END AS animal_history_link " +
                        " FROM wnprc.animal_requests a " +
                        "WHERE a.rowid=" + ExprColumn.STR_TABLE_ALIAS + ".rowid  LIMIT 1)  " +
                        ")";

                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, animal_history_link, sql, JdbcType.VARCHAR);
                newCol.setLabel("Animal History Link");
                newCol.setDescription("Provides a link to the animal history records given the animal ids that were selected.");
                newCol.setURL(StringExpressionFactory.create(  us.getContainer().getPath() +   "/ehr-animalHistory.view?#subjects:${animalidstooffer}&inputType:multiSubject&showReport:0&activeReport:abstractReport"));
                table.addColumn(newCol);
                newCol.setDisplayColumnFactory(new DisplayColumnFactory()
                {
                    @Override
                    public DisplayColumn createRenderer(ColumnInfo colInfo)
                    {
                        if (us.getContainer().hasPermission(currentUser, WNPRCAnimalRequestsViewPermission.class) || us.getContainer().hasPermission(currentUser, AdminPermission.class))
                        {
                            return new AnimalReportLink(colInfo);
                        }
                        else
                        {
                            return new AnimalReportLinkQCStateConditional(colInfo, currentUser);
                        }
                    }
                });

        }

        //column to report how many animals in this request were assigned to a project
        if (table.getColumn("num_animals_assigned") == null) {
            String num_animals_assigned = "num_animals_assigned";
            TableInfo assignmentTable = getRealTableForDataset(table, "assignment");

            // Adding null check here to keep teamcity happy otherwise 'WNPRCComplianceTrainingTest.testSopSubmission' test
            // results in server side error: Cannot invoke "org.labkey.api.data.TableInfo.getName()" because "assignmentTable" is null
            // This test does not set up a full EHR folder, which is why it cannot find the assignment table.
            if (null != assignmentTable)
            {
                String theQuery = "( " +
                        "(SELECT " +
                        "(CASE WHEN COUNT(*) = 0 " +
                        " THEN null " +
                        " ELSE COUNT(*) " +
                        " END) as num_animals_assigned " +
                        " FROM studydataset." + assignmentTable.getName() + " a " +
                        "WHERE a.animal_request_rowid=" + ExprColumn.STR_TABLE_ALIAS + ".rowid )  " +
                        ")";

                SQLFragment sql = new SQLFragment(theQuery);

                ExprColumn newCol = new ExprColumn(table, num_animals_assigned, sql, JdbcType.VARCHAR);
                newCol.setDescription("Shows the number of animals assigned to a project related to this animal request.");
                table.addColumn(newCol);
            }
            else
            {
                _log.warn("Unable to customize column 'num_animals_assigned', 'study.assignment' dataset not found.");
            }
        }

        // Add friendly request number, this number is replacing the rowid as the request number, which allows us to edit it
        // This number right now is the asc order of the rowids.
        SQLFragment sqlReqNum = new SQLFragment();
        sqlReqNum.append("(");
        sqlReqNum.append("SELECT (");
        sqlReqNum.append("SELECT COUNT(*) FROM ");
        sqlReqNum.append(table.getFromSQL("r2"));
        sqlReqNum.append(" WHERE");
        sqlReqNum.append(" r2.rowid <= r1.rowid");
        sqlReqNum.append(") AS request_number");
        sqlReqNum.append(" FROM ");
        sqlReqNum.append(table.getFromSQL("r1"));
        sqlReqNum.append(" WHERE r1.rowid = ");
        sqlReqNum.append(ExprColumn.STR_TABLE_ALIAS);
        sqlReqNum.append(".rowid");
        sqlReqNum.append(")");
        ExprColumn newColReqNum = new ExprColumn(table, "request_number", sqlReqNum, JdbcType.VARCHAR);
        newColReqNum.setLabel("#");
        newColReqNum.setDescription("Animal request number");
        table.addColumn(newColReqNum);
    }

    private BaseColumnInfo getWrappedIdCol(UserSchema us, AbstractTableInfo ds, String name, String queryName)
    {
        String ID_COL = "Id";
        WrappedColumn col = new WrappedColumn(ds.getColumn(ID_COL), name);
        col.setReadOnly(true);
        col.setIsUnselectable(true);
        col.setUserEditable(false);
        col.setFk(QueryForeignKey.from(us, ds.getContainerFilter())
                .table(queryName)
                .key(ID_COL)
                .display(ID_COL));

        return col;
    }

    private UserSchema getStudyUserSchema(AbstractTableInfo ds)
    {
        return getUserSchema(ds, "study");
    }

    @Override
    public UserSchema getUserSchema(AbstractTableInfo ds, String name)
    {
        UserSchema us = ds.getUserSchema();
        if (us != null)
        {
            if (name.equalsIgnoreCase(us.getName()))
                return us;

            return QueryService.get().getUserSchema(us.getUser(), us.getContainer(), name);
        }

        return null;
    }

    private  void appendEnddateFuture(AbstractTableInfo ti, String sourceColName)
    {
        ColumnInfo sourceCol = ti.getColumn(sourceColName);
        if (sourceCol == null)
        {
            // Normally this should not happen, but importing during tests will load studyData first before specific columns
            _log.warn("Unable to find column: " + sourceColName + " on table " + ti.getSelectName());
            return;
        }

        String name = sourceCol.getName();
        if (ti.getColumn(name + "CoalescedFuture") == null)
        {
            SQLFragment sql = new SQLFragment("CAST(COALESCE(").append(sourceCol.getValueSql(ExprColumn.STR_TABLE_ALIAS)).append(",  {fn timestampadd(SQL_TSI_DAY, 365, {fn curdate()})}) as date)");
            //SQLFragment sql = new SQLFragment("CAST(COALESCE(" + ExprColumn.STR_TABLE_ALIAS + "." + sourceCol.getSelectName() + ",  {fn curdate()} + integer '365')  as date)");
            ExprColumn col = new ExprColumn(ti, name + "CoalescedFuture", sql, JdbcType.DATE);
            col.setCalculated(true);
            col.setUserEditable(false);
            col.setHidden(true);
            col.setLabel(col.getLabel() + ", CoalescedFuture");

            if (sourceCol.getFormat() != null)
                col.setFormat(sourceCol.getFormat());

            ti.addColumn(col);
        }

    }

    //TODO: Look how to use another UI to allow for better support for virtual columns
   /* public static  class ContactsColumn extends DataColumn
    {
        public ContactsColumn(ColumnInfo colInfo)
        {
            super(colInfo);
        }

        @Override
        public Object getValue(RenderContext ctx)
        {
            Object value =  super.getValue(ctx);
            StringBuffer readableContacts = new StringBuffer();
            if(value != null)
            {
                //TODO:parse the value into integers to display users
                String contacts = value.toString();

                if (contacts.contains(","))
                {

                    List<String> contactList = new ArrayList<>(Arrays.asList(contacts.split(",")));
                    Iterator<String> contactsIterator = contactList.iterator();
                    while (contactsIterator.hasNext())
                    {
                        User singleContact = UserManager.getUser(Integer.parseInt(contactsIterator.next()));
                        readableContacts.append(singleContact.getDisplayName(singleContact));
                        readableContacts.append(" ");
                        System.out.println("readable contact "+readableContacts);
                    }
                    return readableContacts;
                }

                if (NumberUtils.isNumber(contacts)){
                    User singleContact = UserManager.getUser(Integer.parseInt(contacts));
                    readableContacts.append(singleContact.getDisplayName(singleContact));
                    return readableContacts;

                }

            }
            return readableContacts;

        }

        @Override
        public Object getDisplayValue(RenderContext ctx)
        {
            return getValue(ctx);
        }


        @Override
        public String getFormattedValue(RenderContext ctx)
        {
            return h(getValue(ctx));
        }
    }*/

   private boolean isExt4Form(String schemaName, String queryName)
   {
       boolean isExt4Form = false;

       SimplerFilter filter = new SimplerFilter("schemaname", CompareType.EQUAL, schemaName).addCondition("queryname", CompareType.EQUAL, queryName);
       //TableInfo ti = DbSchema.get("ehr", DbSchemaType.Module).getTable(EHRSchema.TABLE_FORM_FRAMEWORK_TYPES);
       TableInfo ti = DbSchema.get("ehr", DbSchemaType.Module).getTable("form_framework_types");
       TableSelector ts = new TableSelector(ti, filter, null);
       String framework;
       if (ts.getMap() != null && ts.getMap().get("framework") != null)
       {
           framework = (String) ts.getMap().get("framework");
           if ("extjs4".equalsIgnoreCase(framework)) {
               isExt4Form = true;
           }
       }

       return isExt4Form;
   }
}
