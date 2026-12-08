/*
 *
 *  * Copyright (c) 2025-2026 Board of Regents of the University of Wisconsin System
 *  *
 *  * Licensed under the Apache License, Version 2.0 (the "License");
 *  * you may not use this file except in compliance with the License.
 *  * You may obtain a copy of the License at
 *  *
 *  *     http://www.apache.org/licenses/LICENSE-2.0
 *  *
 *  * Unless required by applicable law or agreed to in writing, software
 *  * distributed under the License is distributed on an "AS IS" BASIS,
 *  * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  * See the License for the specific language governing permissions and
 *  * limitations under the License.
 *
 */

package org.labkey.cageui.table;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.labkey.api.data.AbstractTableInfo;
import org.labkey.api.data.DbSchema;
import org.labkey.api.data.DbSchemaType;
import org.labkey.api.data.JdbcType;
import org.labkey.api.data.SQLFragment;
import org.labkey.api.data.TableInfo;
import org.labkey.api.ldk.table.AbstractTableCustomizer;
import org.labkey.api.query.ExprColumn;

public class CageUICustomizer extends AbstractTableCustomizer
{

    protected static final Logger _log = LogManager.getLogger(CageUICustomizer.class);

    public CageUICustomizer()
    {

    }

    @Override
    public void customize(TableInfo table)
    {
        if (table instanceof AbstractTableInfo)
        {
            if (table.getName().equalsIgnoreCase("rack_types") && table.getSchema().getName().equalsIgnoreCase("cageui"))
            {
                customizeRackTypesTable((AbstractTableInfo) table);
            }
            if (table.getName().equalsIgnoreCase("housing_condition_records") && table.getSchema().getName().equalsIgnoreCase("cageui"))
            {
                customizeHousingConditionRecordsTable((AbstractTableInfo) table);
            }
            if (table.getName().equalsIgnoreCase("cages") && table.getSchema().getName().equalsIgnoreCase("cageui"))
            {
                customizeCagesTable((AbstractTableInfo) table);
            }
        }
    }

    private void customizeRackTypesTable(AbstractTableInfo ti)
    {
        SQLFragment sqlSqft = new SQLFragment("(SELECT ROUND((length / 12 * width / 12), 2) as sqft)");
        ExprColumn newColSqft = new ExprColumn(ti, "sqft", sqlSqft, JdbcType.VARCHAR);
        newColSqft.setLabel("Square Feet");
        newColSqft.setDescription("Square footage of the cages in the rack type");
        ti.addColumn(newColSqft);

        TableInfo lookupsTable = DbSchema.get("ehr_lookups", DbSchemaType.Module).getTable("lookups");

        SQLFragment sqlName = new SQLFragment();
        sqlName.append("(");
        sqlName.append("COALESCE((SELECT CAST(l.title AS TEXT) FROM ");
        sqlName.append(lookupsTable.getFromSQL("l"));
        sqlName.append(" WHERE l.set_name = 'cageui_item_types'");
        sqlName.append(" AND l.value = CAST(" + ExprColumn.STR_TABLE_ALIAS + ".type AS VARCHAR)), '')");
        sqlName.append(" || '-' || ");
        sqlName.append("COALESCE((SELECT CAST(l.title AS TEXT) FROM ");
        sqlName.append(lookupsTable.getFromSQL("l"));
        sqlName.append(" WHERE l.set_name = 'cageui_rack_manufacturers'");
        sqlName.append(" AND l.value = " + ExprColumn.STR_TABLE_ALIAS + ".manufacturer), '')");
        sqlName.append(" || '-' || ");
        sqlName.append("COALESCE(CAST(" + ExprColumn.STR_TABLE_ALIAS + ".size AS TEXT), '')");
        sqlName.append(" || CASE WHEN " + ExprColumn.STR_TABLE_ALIAS + ".stationary");
        sqlName.append(" THEN '-Stationary' ELSE '' END");
        sqlName.append(")");

        ExprColumn nameCol = new ExprColumn(ti, "displayName", sqlName, JdbcType.VARCHAR,
                ti.getColumn("type"), ti.getColumn("manufacturer"),
                ti.getColumn("size"), ti.getColumn("stationary"));
        nameCol.setLabel("Display Name");
        nameCol.setDescription("Name of the rack type combining several columns into a string so the users have a detailed view of what they are choosing");
        ti.addColumn(nameCol);
    }

    private void customizeHousingConditionRecordsTable(AbstractTableInfo ti)
    {
        SQLFragment sql = new SQLFragment("(SELECT CONCAT(pair_condition, social_condition) as final_condition)");
        ExprColumn newCol = new ExprColumn(ti, "final_condition", sql, JdbcType.VARCHAR);
        newCol.setLabel("Final Condition");
        newCol.setDescription("Final condition concatenated from pair_condition and social_condition");
        ti.addColumn(newCol);
    }

    private void customizeCagesTable(AbstractTableInfo ti)
    {

        TableInfo roomsTable = DbSchema.get("ehr_lookups", DbSchemaType.Module).getTable("rooms");
        TableInfo lookupsTable = DbSchema.get("ehr_lookups", DbSchemaType.Module).getTable("lookups");
        TableInfo racksTable = DbSchema.get("cageui", DbSchemaType.Module).getTable("racks");
        TableInfo rackTypesTable = DbSchema.get("cageui", DbSchemaType.Module).getTable("rack_types");

        /*
            SELECT
                CONCAT(r.room, '-', LPAD(c.cage_number, 4, '0')) AS "room-cage"
            FROM
                cageui.cages c
                INNER JOIN cageui.racks r ON c.rack = r.objectid
                INNER JOIN ehr_lookups.rooms room ON r.room = room.objectid
            ORDER BY
                r.room, c.cage_number;
         */

        SQLFragment nameSubquery = new SQLFragment();
        nameSubquery.append("(");
        nameSubquery.append("SELECT cit.title || ' ' || " + ExprColumn.STR_TABLE_ALIAS + ".cage_number as display_name ");
        nameSubquery.append("FROM ");
        nameSubquery.append(rackTypesTable.getFromSQL("rt"));
        nameSubquery.append(" LEFT JOIN ");
        nameSubquery.append(racksTable.getFromSQL("r"));
        nameSubquery.append(" ON rt.rowid = r.rack_type ");
        nameSubquery.append(" LEFT JOIN ");
        nameSubquery.append("( SELECT value, title FROM " );
        nameSubquery.append(lookupsTable.getFromSQL("cit"));
        nameSubquery.append(" WHERE cit.set_name = 'cageui_item_types') as cit");
        nameSubquery.append(" ON CAST(cit.value as INTEGER) = rt.type ");
        nameSubquery.append(" WHERE " + ExprColumn.STR_TABLE_ALIAS + ".rack = r.objectid");
        nameSubquery.append(")");


        SQLFragment locationSubquery = new SQLFragment();
        locationSubquery.append("(");
        locationSubquery.append("SELECT r.room || '-' || ");
        locationSubquery.append(nameSubquery);
        locationSubquery.append(" FROM ");
        locationSubquery.append(racksTable.getFromSQL("r"));
        locationSubquery.append(" WHERE " + ExprColumn.STR_TABLE_ALIAS + ".rack = r.objectid");
        locationSubquery.append(")");

        ExprColumn locationCol = new ExprColumn(ti, "location", locationSubquery, JdbcType.VARCHAR);
        locationCol.setLabel("Location");
        locationCol.setDescription("Cage location as provided by cageui.cagesInRoom");

        ExprColumn displayNameCol = new ExprColumn(ti, "display_name", nameSubquery, JdbcType.VARCHAR);
        displayNameCol.setLabel("Display Name");
        ti.addColumn(displayNameCol);
        ti.addColumn(locationCol);
    }



}

