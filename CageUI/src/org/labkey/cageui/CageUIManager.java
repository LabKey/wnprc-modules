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

package org.labkey.cageui;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Logger;
import org.labkey.api.action.ApiSimpleResponse;
import org.labkey.api.cache.Cache;
import org.labkey.api.cache.CacheManager;
import org.labkey.api.data.CompareType;
import org.labkey.api.data.Container;
import org.labkey.api.data.DbSchema;
import org.labkey.api.data.DbSchemaType;
import org.labkey.api.data.DbScope;
import org.labkey.api.data.PropertyManager;
import org.labkey.api.data.SimpleFilter;
import org.labkey.api.data.TableInfo;
import org.labkey.api.data.TableSelector;
import org.labkey.api.module.Module;
import org.labkey.api.module.ModuleLoader;
import org.labkey.api.module.ModuleProperty;
import org.labkey.api.query.BatchValidationException;
import org.labkey.api.query.DuplicateKeyException;
import org.labkey.api.query.FieldKey;
import org.labkey.api.query.QueryService;
import org.labkey.api.query.QueryUpdateService;
import org.labkey.api.query.QueryUpdateServiceException;
import org.labkey.api.query.UserSchema;
import org.labkey.api.query.ValidationException;
import org.labkey.api.security.User;
import org.labkey.api.security.UserManager;
import org.labkey.api.security.ValidEmail;
import org.labkey.api.util.JsonUtil;
import org.labkey.api.util.logging.LogHelper;
import org.labkey.cageui.action.AdoptionDataForm;
import org.labkey.cageui.action.AllHistoryForm;
import org.labkey.cageui.action.BundledForms;
import org.labkey.cageui.action.CageHistoryForm;
import org.labkey.cageui.action.CageHistoryFormWithContext;
import org.labkey.cageui.action.CageModificationHistoryForm;
import org.labkey.cageui.action.CagesForm;
import org.labkey.cageui.action.GhostCagesForm;
import org.labkey.cageui.action.GhostRacksForm;
import org.labkey.cageui.action.HousingConditionRecordsForm;
import org.labkey.cageui.action.HousingForm;
import org.labkey.cageui.action.LayoutHistoryForm;
import org.labkey.cageui.action.RackHistoryForm;
import org.labkey.cageui.action.RackHistoryFormWithContext;
import org.labkey.cageui.action.RackTypesForm;
import org.labkey.cageui.action.RacksForm;
import org.labkey.cageui.action.RoomHistoryForm;
import org.labkey.cageui.action.TemplateLayoutHistoryForm;
import org.labkey.cageui.model.Cage;
import org.labkey.cageui.model.Manufacturer;
import org.labkey.cageui.model.ModData;
import org.labkey.cageui.model.ModTypes;
import org.labkey.cageui.model.Rack;
import org.labkey.cageui.model.RackCondition;
import org.labkey.cageui.model.RackGroup;
import org.labkey.cageui.model.RackTypes;
import org.labkey.cageui.model.Room;
import org.labkey.cageui.model.RoomObject;
import org.labkey.cageui.model.SessionLog;
import org.labkey.cageui.notification.CageUIHousingTransferNotification;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.stream.Collectors;

public class CageUIManager
{
    private static final CageUIManager _instance = new CageUIManager();
    public static final String EHRAdminUserPropName = "EHRAdminUser";

    private final Cache<String, Map<String, Map<String, Map<String, Object>>>> _cache;

    private static final Logger _log = LogHelper.getLogger(CageUIManager.class, "Details of comparing data types with expectations, DB status");


    private CageUIManager()
    {
        // prevent external construction with a private default constructor
        _cache = CacheManager.getCache(String.class, 1000, CacheManager.UNLIMITED, "CageUICache");
    }

    public static CageUIManager get()
    {
        return _instance;
    }

    public Cache<String, Map<String, Map<String, Map<String, Object>>>> getCache()
    {
        return _cache;
    }

    public User getEHRUser(Container c)
    {
        return getEHRUser(c, true);
    }


    public User getEHRUser(Container c, boolean logOnError)
    {
        try
        {
            Module ehr = ModuleLoader.getInstance().getModule("EHR");
            ModuleProperty mp = ehr.getModuleProperties().get(CageUIManager.EHRAdminUserPropName);
            String emailAddress = PropertyManager.getCoalescedProperty(PropertyManager.SHARED_USER, c, mp.getCategory(), CageUIManager.EHRAdminUserPropName);
            if (emailAddress == null)
            {
                if (logOnError)
                    _log.warn("Attempted to access EHR email module property from container: " + (c == null ? null : c.getPath()) + ", but it was null.  Some code may not work as expected.", new Exception());
                return null;
            }

            ValidEmail email = new ValidEmail(emailAddress);
            return UserManager.getUser(email);
        }
        catch (ValidEmail.InvalidEmailException e)
        {
            throw new RuntimeException(e);
        }
    }

    public Map<String, Object> createHousingTaskRecord(String taskId, User user)
    {
        Map<String, Object> taskRecord = new HashMap<String, Object>();
        taskRecord.put("taskid", taskId);
        taskRecord.put("title", "Housing Test");
        taskRecord.put("category", "task");
        taskRecord.put("formType", "Housing");
        taskRecord.put("assignedTo", user.getUserId());
        return taskRecord;
    }

    // Helper function to wrap arraylist to labkeys List<Map<String, Object>> for data submission
    public <E> List<Map<String, Object>> convertToMapList(
            ArrayList<E> objects,
            String... excludeFields)  // varargs for convenience; you can also pass List<String>
    {
        if (objects == null) {
            return new ArrayList<>();
        }

        try {
            ObjectMapper objectMapper = new ObjectMapper();
            objectMapper.setTimeZone(TimeZone.getDefault());

            // Convert varargs or array to a Set for efficient lookup
            Set<String> exclusionSet = excludeFields != null ?
                    new HashSet<>(Arrays.asList(excludeFields)) :
                    Collections.emptySet();

            List<Map<String, Object>> result = new ArrayList<>();

            for (E object : objects) {
                if (object != null) {
                    Map<String, Object> rawMap = objectMapper.convertValue(object,
                            new TypeReference<Map<String, Object>>() {});

                    // Filter out excluded fields
                    Map<String, Object> filteredMap = new LinkedHashMap<>(rawMap.size());
                    for (Map.Entry<String, Object> entry : rawMap.entrySet()) {
                        if (!exclusionSet.contains(entry.getKey())) {
                            filteredMap.put(entry.getKey(), entry.getValue());
                        }
                    }
                    result.add(filteredMap);
                } else {
                    result.add(null);
                }
            }

            return result;
        } catch (Exception e) {
            throw new RuntimeException("Error converting objects to map list", e);
        }
    }

    // Function to finalize the session log, errors occured is true
    public static SessionLog finalizeSessionLog(SessionLog oldSessionLog, Boolean errorsOccurred){
        oldSessionLog.setEndTime(new Date());
        oldSessionLog.setErrorsOccurred(errorsOccurred);
        return oldSessionLog;
    }
    // Function to finalize the session log, errors occured is false
    public static SessionLog finalizeSessionLog(SessionLog oldSessionLog, Boolean errorsOccurred, String historyId){
        oldSessionLog.setEndTime(new Date());
        oldSessionLog.setErrorsOccurred(errorsOccurred);
        oldSessionLog.setTaskId(historyId);
        return oldSessionLog;
    }

    // Helper function to wrap class object to labkeys List<Map<String, Object>> for data submission
    public <E> List<Map<String, Object>> convertToMapList(E object, String... excludeFields) {
        if (object == null) {
            return Collections.singletonList(null); // better than Arrays.asList(null) for clarity
        }

        try {
            ObjectMapper objectMapper = new ObjectMapper();
            
            objectMapper.setTimeZone(TimeZone.getDefault());

            // Convert exclusion args to Set (handle null safely)
            Set<String> exclusionSet = excludeFields != null
                    ? new HashSet<>(Arrays.asList(excludeFields))
                    : Collections.emptySet();

            Map<String, Object> rawMap = objectMapper.convertValue(object,
                    new TypeReference<Map<String, Object>>() {});

            // Filter out excluded fields
            Map<String, Object> filteredMap = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : rawMap.entrySet()) {
                if (!exclusionSet.contains(entry.getKey())) {
                    filteredMap.put(entry.getKey(), entry.getValue());
                }
            }

            return Collections.singletonList(filteredMap);
        } catch (Exception e) {
            throw new RuntimeException("Error converting object to map", e);
        }
    }


    /*
        Helper function to submit the session log
     */
    public ApiSimpleResponse submitSessionLog(SessionLog sessionLog, User user, Container container) throws Exception {
        BatchValidationException batchErrors = new BatchValidationException();
        ApiSimpleResponse response = new ApiSimpleResponse();
        UserSchema wnprcSchema = QueryService.get().getUserSchema(user, container, "wnprc");

        TableInfo table = wnprcSchema.getTable("session_log");
        QueryUpdateService qus = table.getUpdateService();
        if (qus == null)
        {
            throw new IllegalStateException(table.getName() + " query update service");
        }

        try (DbScope.Transaction tx = CageUISchema.getInstance().getSchema().getScope().ensureTransaction())
        {

            if (sessionLog != null)
            {
                qus.insertRows(user, container, convertToMapList(sessionLog), batchErrors, null, null);
            }

            if (batchErrors.hasErrors())
            {
                response.put("success", false);
                response.put("errors", batchErrors);
                return response;
            }
            tx.commit();
            response.put("success", true);
        }
        catch (QueryUpdateServiceException | BatchValidationException | DuplicateKeyException | RuntimeException |
               SQLException e)
        {
            throw new ValidationException(e.getMessage());
        }
        return response;
    }

    /*
        Helper function to submit the housing transfer
     */
    public ApiSimpleResponse submitHousingTransfer(ArrayList<HousingForm> housingRecords, ArrayList<HousingConditionRecordsForm> housingConditionRecords, Map<String, Object> taskRecord, User user, Container container, String layoutChangeId) throws Exception {
        return submitHousingTransfer(housingRecords, housingConditionRecords, taskRecord, user, container, layoutChangeId, false);
    }

    public ApiSimpleResponse submitHousingTransfer(ArrayList<HousingForm> housingRecords, ArrayList<HousingConditionRecordsForm> housingConditionRecords, Map<String, Object> taskRecord, User user, Container container, String layoutChangeId, boolean isForceSubmit) throws Exception {
        BatchValidationException batchErrors = new BatchValidationException();
        ApiSimpleResponse response = new ApiSimpleResponse();

        UserSchema studySchema = QueryService.get().getUserSchema(user, container, "study");
        UserSchema cageUISchema = QueryService.get().getUserSchema(user, container, "cageui");

        TableInfo studyHousingTable = studySchema.getTable("housing_test");
        TableInfo cageUIHousingConditionTable = cageUISchema.getTable("housing_condition_records");
        TableInfo cageUIAllHistoryTable = cageUISchema.getTable("all_history");

        QueryUpdateService studyHousingQus = studyHousingTable.getUpdateService();
        QueryUpdateService cageUIHousingConditionQus = cageUIHousingConditionTable.getUpdateService();
        QueryUpdateService cageUIAllHistoryQus = cageUIAllHistoryTable.getUpdateService();

        List<Map<String, Object>> insertedHousingRows;
        List<Map<String, Object>> insertedTask = List.of();

        if (studyHousingQus == null)
        {
            throw new IllegalStateException(studyHousingTable.getName() + " query update service");
        }

        if (cageUIHousingConditionQus == null)
        {
            throw new IllegalStateException(cageUIHousingConditionTable.getName() + " query update service");
        }

        if (cageUIAllHistoryQus == null)
        {
            throw new IllegalStateException(cageUIAllHistoryTable.getName() + " query update service");
        }

        boolean isUpdate = (taskRecord == null || taskRecord.isEmpty());

        try (DbScope.Transaction tx = CageUISchema.getInstance().getSchema().getScope().ensureTransaction())
        {
            List<Map<String, Object>> housingMapList = convertToMapList(housingRecords, "alert");
            List<Map<String, Object>> housingCodesMapList = convertToMapList(housingConditionRecords);
            Map<String, Object> housingExtraContext = new HashMap<>();
            housingExtraContext.put("housingRows", housingMapList);
            housingExtraContext.put("isForceSubmit", isForceSubmit);
            housingExtraContext.put("forceSubmit", isForceSubmit);

            if(layoutChangeId != null){
                AllHistoryForm formToClose = getAllHistoryFromId(layoutChangeId);
                AllHistoryForm formToEnd = getAllHistory(formToClose.getRoom());
                ArrayList<AllHistoryForm> formsToUpdate = new ArrayList<>();
                formToEnd.setEndDate(formToClose.getStartDate());
                formToClose.setQcState(1); // mark as completed
                formToEnd.setQcState(1);
                formsToUpdate.add(formToEnd);
                formsToUpdate.add(formToClose);
                cageUIAllHistoryQus.updateRows(user, container, convertToMapList(formsToUpdate), null, batchErrors, null, null);
            }

            if (isUpdate) {
                housingExtraContext.put("event", "update");

                insertedHousingRows = studyHousingQus.updateRows(user, container, housingMapList, null, batchErrors, null, housingExtraContext);
                if (!housingCodesMapList.isEmpty()) {
                    cageUIHousingConditionQus.updateRows(user, container, housingCodesMapList, null, batchErrors, null, null);
                }
            } else {
                UserSchema ehrSchema = QueryService.get().getUserSchema(user, container, "ehr");
                TableInfo ehrTasksTable = ehrSchema.getTable("tasks");
                QueryUpdateService ehrTasksQus = ehrTasksTable.getUpdateService();
                if (ehrTasksQus == null)
                {
                    throw new IllegalStateException(ehrTasksTable.getName() + " query update service");
                }
                housingExtraContext.put("event", "insert");
                insertedHousingRows = studyHousingQus.insertRows(user, container, housingMapList, batchErrors, null, housingExtraContext);
                if (!housingCodesMapList.isEmpty()) {
                    cageUIHousingConditionQus.insertRows(user, container, housingCodesMapList, batchErrors, null, null);
                }
                insertedTask = ehrTasksQus.insertRows(user, container, convertToMapList(taskRecord), batchErrors, null, null);
            }

            if (batchErrors.hasErrors())
            {
                response.put("success", false);
                response.put("errors", batchErrors);
                return response;
            }

            // Map the generated LSIDs back into the HousingForm objects to use for notifications.
            if (insertedHousingRows != null)
            {
                for (int i = 0; i < housingRecords.size(); i++)
                {
                    Map<String, Object> rowMap = insertedHousingRows.get(i);
                    Object lsid = rowMap.get("lsid");
                    if (lsid != null)
                    {
                        housingRecords.get(i).setLsid(lsid.toString());
                    }
                    // For the task we overwrite the previous tasks UUID with the tasks rowid for the notifications.
                    if(insertedTask != null && !insertedTask.isEmpty() && insertedTask.get(0).get("taskid") != null){
                        housingRecords.get(i).setTaskId(String.valueOf(insertedTask.get(0).get("rowid")));
                    }
                }
            }

            tx.commit();
            response.put("success", true);
        }
        catch (QueryUpdateServiceException | BatchValidationException | DuplicateKeyException | RuntimeException |
               SQLException e)
        {
            throw new ValidationException(e.getMessage());
        }
        return response;
    }

    /*
        Helper function that takes the bundled forms and submits them to the appropriate tables

        @param newForms the bundled forms to submit
        @param user the user submitting the forms
        @param container the container the forms are being submitted in
        @return ApiSimpleResponse with success or failure
     */
    public ApiSimpleResponse submitLayoutHistory(BundledForms newForms, User user, Container container) throws Exception
    {
        BatchValidationException batchErrors = new BatchValidationException();
        ApiSimpleResponse response = new ApiSimpleResponse();
        UserSchema cageUISchema = QueryService.get().getUserSchema(user, container, "cageui");
        UserSchema ehrLookupsSchema = QueryService.get().getUserSchema(user, container, "ehr_lookups");
        Map<String, Object> cagesExtraContext = new HashMap<>();
        Map<String, Object> racksExtraContext = new HashMap<>();

        cagesExtraContext.put("history_id", newForms.getNewAllHistoryForm().getHistoryId());
        cagesExtraContext.put("QCState", newForms.getNewAllHistoryForm().getQcState());
        racksExtraContext.put("history_id", newForms.getNewAllHistoryForm().getHistoryId());
        racksExtraContext.put("QCState", newForms.getNewAllHistoryForm().getQcState());


        TableInfo ehrLookupsRoomsTable = ehrLookupsSchema.getTable("rooms");
        QueryUpdateService ehrLookupsRoomsQus = ehrLookupsRoomsTable.getUpdateService();
        if (ehrLookupsRoomsQus == null)
        {
            throw new IllegalStateException(ehrLookupsRoomsTable.getName() + " query update service");
        }

        TableInfo templateLayoutHistoryTable = cageUISchema.getTable("template_layout_history");
        QueryUpdateService templateQus = templateLayoutHistoryTable.getUpdateService();
        if (templateQus == null)
        {
            throw new IllegalStateException(templateLayoutHistoryTable.getName() + " query update service");
        }

        TableInfo allHistoryTable = cageUISchema.getTable("all_history");
        QueryUpdateService allHistoryQus = allHistoryTable.getUpdateService();
        if (allHistoryQus == null)
        {
            throw new IllegalStateException(allHistoryTable.getName() + " query update service");
        }

        TableInfo layoutHistoryTable = cageUISchema.getTable("layout_history");
        QueryUpdateService layoutHistoryQus = layoutHistoryTable.getUpdateService();
        if (layoutHistoryQus == null)
        {
            throw new IllegalStateException(layoutHistoryTable.getName() + " query update service");
        }

        TableInfo roomHistoryTable = cageUISchema.getTable("room_history");
        QueryUpdateService roomHistoryQus = roomHistoryTable.getUpdateService();
        if (roomHistoryQus == null)
        {
            throw new IllegalStateException(roomHistoryTable.getName() + " query update service");
        }

        TableInfo cageModHistoryTable = cageUISchema.getTable("cage_modifications_history");
        QueryUpdateService cageModHistoryQus = cageModHistoryTable.getUpdateService();
        if (cageModHistoryQus == null)
        {
            throw new IllegalStateException(cageModHistoryTable.getName() + " query update service");
        }

        TableInfo cageHistoryTable = cageUISchema.getTable("cage_history");
        QueryUpdateService cageHistoryQus = cageHistoryTable.getUpdateService();
        if (cageHistoryQus == null)
        {
            throw new IllegalStateException(cageHistoryTable.getName() + " query update service");
        }

        TableInfo rackHistoryTable = cageUISchema.getTable("rack_history");
        QueryUpdateService rackHistoryQus = rackHistoryTable.getUpdateService();
        if (rackHistoryQus == null)
        {
            throw new IllegalStateException(rackHistoryTable.getName() + " query update service");
        }

        TableInfo ghostCagesTable = cageUISchema.getTable("ghost_cages");
        QueryUpdateService ghostCagesQus = ghostCagesTable.getUpdateService();
        if (ghostCagesQus == null)
        {
            throw new IllegalStateException(ghostCagesTable.getName() + " query update service");
        }

        TableInfo ghostRacksTable = cageUISchema.getTable("ghost_racks");
        QueryUpdateService ghostRacksQus = ghostRacksTable.getUpdateService();
        if (ghostRacksQus == null)
        {
            throw new IllegalStateException(ghostRacksTable.getName() + " query update service");
        }

        try (DbScope.Transaction tx = CageUISchema.getInstance().getSchema().getScope().ensureTransaction())
        {


            if (newForms.getEhrRoomsForm() != null)
            {
                ehrLookupsRoomsQus.updateRows(user, container, Collections.singletonList(newForms.getEhrRoomsForm()), null, batchErrors, null, null);
            }

            if (newForms.getTemplateLayoutHistoryForm() != null)
            {
                templateQus.insertRows(user, container, convertToMapList(newForms.getTemplateLayoutHistoryForm()), batchErrors, null, null);
            }

            if (newForms.getNewAllHistoryForm() != null)
            {
                allHistoryQus.insertRows(user, container, convertToMapList(newForms.getNewAllHistoryForm()), batchErrors, null, null);
            }

            if (newForms.getPrevAllHistoryForm() != null)
            {
                allHistoryQus.updateRows(user, container, convertToMapList(newForms.getPrevAllHistoryForm()), null, batchErrors, null, null);
            }

            if (newForms.getLayoutHistoryForm() != null)
            {
                layoutHistoryQus.insertRows(user, container, convertToMapList(newForms.getLayoutHistoryForm()), batchErrors, null, null);
            }

            if (newForms.getRoomHistoryForm() != null)
            {
                roomHistoryQus.insertRows(user, container, convertToMapList(newForms.getRoomHistoryForm()), batchErrors, null, null);
            }

            if (newForms.getCageModificationHistoryForm() != null)
            {
                cageModHistoryQus.insertRows(user, container, convertToMapList(newForms.getCageModificationHistoryForm()), batchErrors, null, null);
            }

            if(newForms.getCageHistoryFormWithContext() != null){
                cagesExtraContext.put("cagesExtraContext", newForms.getCageHistoryFormWithContext().getExtraContext());
                cageHistoryQus.insertRows(user, container, convertToMapList(newForms.getCageHistoryFormWithContext().getCageHistoryForm()), batchErrors, null, cagesExtraContext);
            }

            if(newForms.getRackHistoryFormWithContext() != null){
                racksExtraContext.put("racksExtraContext", newForms.getRackHistoryFormWithContext().getExtraContext());
                rackHistoryQus.insertRows(user, container, convertToMapList(newForms.getRackHistoryFormWithContext().getRackHistoryForms()), batchErrors, null, racksExtraContext);
            }

            if (newForms.getNewGhostCagesForm() != null)
            {
                ghostCagesQus.insertRows(user, container, convertToMapList(newForms.getNewGhostCagesForm()), batchErrors, null, null);
            }

            if (newForms.getNewGhostRacksForm() != null)
            {
                ghostRacksQus.insertRows(user, container, convertToMapList(newForms.getNewGhostRacksForm()), batchErrors, null, null);
            }

            if (batchErrors.hasErrors())
            {
                response.put("success", false);
                response.put("errors", batchErrors);
                return response;
            }

            tx.commit();
            response.put("success", true);
            response.put("historyid", newForms.getNewAllHistoryForm().getHistoryId());
        }
        catch (QueryUpdateServiceException | BatchValidationException | DuplicateKeyException | RuntimeException |
               SQLException e)
        {
            throw new ValidationException(e.getMessage());
        }
        return response;
    }

    public static int findLastNumberAfterDash(String input)
    {
        if (input == null || input.isEmpty())
        {
            throw new IllegalArgumentException("Input string cannot be null or empty");
        }

        int lastDashIndex = input.lastIndexOf('-');

        if (lastDashIndex == -1)
        {
            throw new IllegalArgumentException("No '-' found in the string");
        }

        String afterLastDash = input.substring(lastDashIndex + 1);

        // Parse the entire number
        try
        {
            return Integer.parseInt(afterLastDash);
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException("No valid number found after the last '-'");
        }
    }

    public static AllHistoryForm getAllHistory(String room)
    {
        TableInfo table = CageUISchema.getInstance().getAllHistoryTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("room"), room, CompareType.EQUAL);
        filter.addCondition(FieldKey.fromString("end_date"), null, CompareType.ISBLANK);
        filter.addCondition(FieldKey.fromString("QCState"), 1, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        AllHistoryForm allHistory = mapper.convertValue(selector.getMap(), AllHistoryForm.class);
        return allHistory;
    }

    public static AllHistoryForm getAllHistoryFromId(String historyid)
    {
        TableInfo table = CageUISchema.getInstance().getAllHistoryTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("historyid"), historyid, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        AllHistoryForm allHistory = mapper.convertValue(selector.getMap(), AllHistoryForm.class);
        return allHistory;
    }

    // If rowid = 0 then this will get the ghost rack type
    public static RackTypesForm getRackType(int rowid)
    {
        TableInfo table = CageUISchema.getInstance().getRackTypesTable();
        SimpleFilter filter = new SimpleFilter();
        if(rowid == 0){
            // Ghost cage type value
            filter.addCondition(FieldKey.fromString("type"), 8, CompareType.EQUAL);
        }else{
            filter.addCondition(FieldKey.fromString("rowid"), rowid, CompareType.EQUAL);
        }
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        RackTypesForm rackType = mapper.convertValue(selector.getMap(), RackTypesForm.class);
        return rackType;
    }

    public static Manufacturer getRackManufacturer(String value)
    {
        TableInfo lookupsTable = DbSchema.get("ehr_lookups", DbSchemaType.Module).getTable("lookups");
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("set_name"), "cageui_rack_manufacturers", CompareType.EQUAL);
        filter.addCondition(FieldKey.fromString("value"), value, CompareType.EQUAL);
        TableSelector selector = new TableSelector(lookupsTable, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        Manufacturer manufacturer = mapper.convertValue(selector.getMap(), Manufacturer.class);
        return manufacturer;
    }

    public static CagesForm getCageForm(String cageObjectId)
    {
        TableInfo table = CageUISchema.getInstance().getCagesTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("objectid"), cageObjectId, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        CagesForm cage = mapper.convertValue(selector.getMap(), CagesForm.class);
        return cage;
    }

    public static RacksForm getRackForm(String rackObjId)
    {
        TableInfo table = CageUISchema.getInstance().getRacksTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("objectid"), rackObjId, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        RacksForm rack = mapper.convertValue(selector.getMap(), RacksForm.class);
        return rack;
    }

    public static ArrayList<CagesForm> getCagesInRack(String rackObjId)
    {
        TableInfo table = CageUISchema.getInstance().getCagesTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("rack"), rackObjId, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        TypeReference<ArrayList<CagesForm>> typeRef = new TypeReference<ArrayList<CagesForm>>() {};
        ArrayList<CagesForm> cagesForm = mapper.convertValue(selector.getMapArray(), typeRef);
        return cagesForm;
    }

    public static ArrayList<RacksForm> getRacksInRoom(String room)
    {
        TableInfo table = CageUISchema.getInstance().getRacksTable();
        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("room"), room, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        TypeReference<ArrayList<RacksForm>> typeRef = new TypeReference<ArrayList<RacksForm>>() {};
        ArrayList<RacksForm> racksForm = mapper.convertValue(selector.getMapArray(), typeRef);
        return racksForm;
    }

    public static ArrayList<AdoptionDataForm> getAdoptionsForId(String id, User user, Container container)
    {
        UserSchema studySchema = QueryService.get().getUserSchema(user, container, "study");
        TableInfo table = studySchema.getTable("adoptions");

        SimpleFilter filter = new SimpleFilter();
        filter.addCondition(FieldKey.fromString("Id"), id, CompareType.EQUAL);
        TableSelector selector = new TableSelector(table, filter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        TypeReference<ArrayList<AdoptionDataForm>> typeRef = new TypeReference<ArrayList<AdoptionDataForm>>() {};
        ArrayList<AdoptionDataForm> form = mapper.convertValue(selector.getMapArray(), typeRef);
        return form;
    }

    public static HousingForm getPreviousHousingForm(String prevFormLsid, User user, Container container)
    {
        UserSchema studySchema = QueryService.get().getUserSchema(user, container, "study");
        TableInfo housingTable = studySchema.getTable("housing_test");
        SimpleFilter housingFilter = new SimpleFilter(FieldKey.fromParts("lsid"), prevFormLsid);
        TableSelector housingSelector = new TableSelector(housingTable, housingFilter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper.convertValue(housingSelector.getMap(), HousingForm.class);
    }

    public static HousingConditionRecordsForm getPreviousHousingConditionRecordForm(String conditionObjectId, User user, Container container)
    {
        UserSchema cageUISchema = QueryService.get().getUserSchema(user, container, "cageui");
        TableInfo conditionTable = cageUISchema.getTable("housing_condition_records");
        SimpleFilter conditionFilter = new SimpleFilter(FieldKey.fromParts("objectid"), conditionObjectId);
        TableSelector conditionSelector = new TableSelector(conditionTable, conditionFilter, null);

        ObjectMapper mapper = JsonUtil.createDefaultMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper.convertValue(conditionSelector.getMap(), HousingConditionRecordsForm.class);
    }


    // ends an all history row
    public static AllHistoryForm endPreviousAllHistory(String room, Date endDate)
    {
        AllHistoryForm allHistory = getAllHistory(room);
        if (allHistory == null) return null;
        allHistory.setEndDate(endDate);
        allHistory.setQcState(1);
        return allHistory;
    }

    // Sets up the new all history row to save, not including history ids
    public static AllHistoryForm startNewAllHistory(String room, boolean isDefault, Date startDate, String historyId, Integer status)
    {
        AllHistoryForm allHistoryToStart = new AllHistoryForm();
        allHistoryToStart.setStartDate(startDate);
        allHistoryToStart.setRoom(room);
        allHistoryToStart.setHistoryId(historyId);
        allHistoryToStart.setQcState(status);
        if (isDefault)
        {
            allHistoryToStart.setValid(false);
            allHistoryToStart.setHistoryType("template");
        }
        else
        {
            allHistoryToStart.setHistoryType("real");
        }
        return allHistoryToStart;
    }

    public static Room createRoomWithReplacedRack(Room originalRoom, String prevRackObjectId, Rack newRack) {

        // Create new room
        Room newRoom = new Room();

        // Copy basic properties using getters and setters
        newRoom.setName(originalRoom.getName());
        newRoom.setObjects(originalRoom.getObjects());
        newRoom.setLayoutData(originalRoom.getLayoutData());
        newRoom.setMods(originalRoom.getMods());

        RackTypes baseType = null;
        boolean isNewRackGhost = newRack.getType().getRackType().isGhost();
        int cagesToRemoveCount = 0;
        boolean foundRack = false;

        // Copy rack groups with racks
        if (originalRoom.getRackGroups() != null) {
            List<RackGroup> newRackGroups = new ArrayList<>();
            for (RackGroup originalRackGroup : originalRoom.getRackGroups()) {
                RackGroup newRackGroup = new RackGroup();
                newRackGroup.setSelectionType(originalRackGroup.getSelectionType());
                newRackGroup.setGroupId(originalRackGroup.getGroupId());
                newRackGroup.setRotation(originalRackGroup.getRotation());
                newRackGroup.setX(originalRackGroup.getX());
                newRackGroup.setY(originalRackGroup.getY());
                newRackGroup.setScale(originalRackGroup.getScale());

                // Copy racks
                if (originalRackGroup.getRacks() != null) {
                    List<Rack> newRacks = new ArrayList<>();
                    for (Rack originalRack : originalRackGroup.getRacks()) {
                        if (originalRack != null && prevRackObjectId.equals(originalRack.getObjectId())) {
                            // Replace the specific rack
                            newRacks.add(newRack);
                            foundRack = true;

                            RackTypes oldType = originalRack.getType().getRackType();
                            RackTypes newType = newRack.getType().getRackType();
                            baseType = oldType.getBaseType();

                            boolean wasOriginalRackGhost = oldType.isGhost();

                            if(originalRoom.getSpecies().equals("Rhesus")){
                                if (!wasOriginalRackGhost && isNewRackGhost) {
                                    // Transition from real to ghost - subsequent cages need to be decremented
                                    cagesToRemoveCount = originalRack.getCages() != null ? originalRack.getCages().size() : 0;
                                } else if (wasOriginalRackGhost && !isNewRackGhost) {
                                    // Transition from ghost to real - subsequent cages need to be incremented
                                    cagesToRemoveCount = -(newRack.getCages() != null ? newRack.getCages().size() : 0);
                                }
                            }
                        } else {
                            // Keep the original rack
                            if (foundRack && cagesToRemoveCount != 0 && originalRack != null && !originalRack.getType().getRackType().isGhost()) {
                                // Update cage numbers for subsequent real racks of the same base type
                                if (originalRack.getType().getRackType().getBaseType() == baseType && originalRack.getCages() != null) {
                                    for (Cage cage : originalRack.getCages()) {
                                        int currentCageNum = findLastNumberAfterDash(cage.getCageNum());
                                        String prefix = cage.getCageNum().substring(0, cage.getCageNum().lastIndexOf('-') + 1);
                                        cage.setCageNum(prefix + (currentCageNum - cagesToRemoveCount));
                                    }
                                }
                            }
                            newRacks.add(originalRack);
                        }
                    }
                    newRackGroup.setRacks(newRacks);
                }

                newRackGroups.add(newRackGroup);
            }
            newRoom.setRackGroups(newRackGroups);
        }

        return newRoom;
    }

    public static class RoomSubmissionService
    {

        private final Container containerId;
        private final User userId;
        private final Room room;
        private final boolean isTemplate;
        private final String prevRoomName;
        private ArrayList<ModData> roomMods;
        private Map<String, Map<String, Double>> cageDims;
        private final RackCondition prevRackCondition;
        private final Integer status;


        public RoomSubmissionService(Container containerId, User userId, boolean isTemplate, String prevRoomName, Room room, ArrayList<ModData> roomMods, RackCondition prevRackCondition, Integer status)
        {
            this.containerId = containerId;
            this.userId = userId;
            this.room = room;
            this.isTemplate = isTemplate;
            this.prevRoomName = prevRoomName;
            this.roomMods = roomMods;
            this.cageDims = new HashMap<>();
            this.prevRackCondition = prevRackCondition;
            this.status = status;
        }

        private void getCageDims()
        {
            // First, build a map of all cages with their modifications
            Map<String, List<ModData>> cageModsMap = new HashMap<>();
            if (this.roomMods != null)
            {
                for (ModData mod : this.roomMods)
                {
                    cageModsMap.computeIfAbsent(mod.getCage(), k -> new ArrayList<>()).add(mod);
                }
            }

            // Find all connected components across racks
            Set<Set<String>> connectedComponents = findConnectedComponents(cageModsMap);

            // Process each connected component
            for (Set<String> component : connectedComponents)
            {
                // Find the first cage in this component (lowest position ID)
                String firstCageId = findFirstCageInComponent(component);

                // Calculate combined dimensions for the first cage
                CombinedDimensionsResult combinedResult = calculateComponentDimensions(component, cageModsMap, firstCageId);

                // Set dimensions for all cages in this component
                for (String cageId : component)
                {
                    Cage cage = findCageById(cageId);
                    if (cage != null)
                    {
                        double length = cageId.equals(firstCageId) ? combinedResult.length : 0;
                        double width = cageId.equals(firstCageId) ? combinedResult.width : 0;
                        double height = cageId.equals(firstCageId) ? combinedResult.height : 0;
                        double sqft = cageId.equals(firstCageId) ? combinedResult.sqft : 0;

                        this.cageDims.put(cage.getCageNum(), Map.ofEntries(
                                Map.entry("length", length),
                                Map.entry("width", width),
                                Map.entry("height", height),
                                Map.entry("sqft", sqft)
                        ));
                    }
                }
            }

            // Handle cages that are not part of any connected component (set to base dimensions)
            this.room.getRackGroups().forEach(rackGroup ->
                    rackGroup.getRacks().forEach(rack ->
                            rack.getCages().forEach(cage -> {
                                if (!this.cageDims.containsKey(cage.getCageNum()))
                                {
                                    RackTypesForm rackType = getRackType(rack.getType().getRowId());
                                    double baseLength = rackType.getLength();
                                    double baseWidth = rackType.getWidth();
                                    double baseHeight = rackType.getHeight();
                                    double baseSqft = (baseLength / 12) * (baseWidth / 12);

                                    this.cageDims.put(cage.getCageNum(), Map.ofEntries(
                                            Map.entry("length", baseLength),
                                            Map.entry("width", baseWidth),
                                            Map.entry("height", baseHeight),
                                            Map.entry("sqft", Math.round(baseSqft * 100.0) / 100.0)
                                    ));
                                }
                            })
                    )
            );
        }

        private Set<Set<String>> findConnectedComponents(Map<String, List<ModData>> cageModsMap)
        {
            Set<Set<String>> components = new HashSet<>();
            Set<String> visited = new HashSet<>();

            this.room.getRackGroups().forEach(rackGroup ->
                    rackGroup.getRacks().forEach(rack ->
                            rack.getCages().forEach(cage -> {
                                if (!visited.contains(cage.getObjectId()))
                                {
                                    Set<String> component = new HashSet<>();
                                    bfsFindComponent(cage.getObjectId(), cageModsMap, component, visited);
                                    if (!component.isEmpty())
                                    {
                                        components.add(component);
                                    }
                                }
                            })
                    )
            );

            return components;
        }

        private void bfsFindComponent(String startCageId, Map<String, List<ModData>> cageModsMap,
                                      Set<String> component, Set<String> visited)
        {
            Queue<String> queue = new LinkedList<>();
            queue.offer(startCageId);
            visited.add(startCageId);
            component.add(startCageId);

            while (!queue.isEmpty())
            {
                String currentCageId = queue.poll();
                List<ModData> currentMods = cageModsMap.getOrDefault(currentCageId, new ArrayList<>());

                // Find all connected cages based on modifications
                Set<String> connectedCages = findCagesConnectedTo(currentCageId, currentMods);

                for (String connectedCageId : connectedCages)
                {
                    if (!visited.contains(connectedCageId))
                    {
                        visited.add(connectedCageId);
                        component.add(connectedCageId);
                        queue.offer(connectedCageId);
                    }
                }
            }
        }

        private Set<String> findCagesConnectedTo(String cageId, List<ModData> currentMods)
        {
            Set<String> connectedCages = new HashSet<>();
            Cage currentCage = findCageById(cageId);

            if (currentCage == null) return connectedCages;

            // Get all modifications that can create connections (NoDivider, CTunnel, NoFloor)
            List<ModData> connectionMods = currentMods.stream()
                    .filter(mod -> mod.getModification() == ModTypes.NoDivider ||
                            mod.getModification() == ModTypes.CTunnel ||
                            mod.getModification() == ModTypes.NoFloor)
                    .collect(Collectors.toList());

            // For each connection-modifying modification on this cage, find connected cages
            for (ModData mod : connectionMods)
            {
                // These mods are shared across cages via parentModId
                String parentModId = mod.getParentModId();
                Optional<ModData> adjModData;
                // If the current mod has a parentModId, find the corresponding adj cage via parentModId = adj cage modId
                if (parentModId != null && !parentModId.isEmpty())
                {
                    adjModData = this.roomMods.stream().filter(mod2 -> mod2.getModId() != null && mod2.getModId().equals(parentModId)).findFirst();
                }
                else
                {
                    // If the current mod does not have a parentModId, find the corresponding adj cage via parentModId = current cage modId
                    adjModData = this.roomMods.stream().filter(mod2 -> mod2.getParentModId() != null && mod2.getParentModId().equals(mod.getModId())).findFirst();
                }
                adjModData.ifPresent(modData -> connectedCages.add(modData.getCage()));
            }

            return connectedCages;
        }

        private String findFirstCageInComponent(Set<String> component)
        {
            String firstCageId = null;
            int minPositionId = Integer.MAX_VALUE;

            for (String cageId : component)
            {
                Cage cage = findCageById(cageId);
                int cageNum = findLastNumberAfterDash(cage.getCageNum());
                if (cage != null && cageNum < minPositionId)
                {
                    minPositionId = cageNum;
                    firstCageId = cageId;
                }
            }

            return firstCageId;
        }

        private Cage findCageById(String cageId)
        {
            for (RackGroup rackGroup : this.room.getRackGroups())
            {
                for (Rack rack : rackGroup.getRacks())
                {
                    for (Cage cage : rack.getCages())
                    {
                        if (cage.getObjectId().equals(cageId))
                        {
                            return cage;
                        }
                    }
                }
            }
            return null;
        }

        private CombinedDimensionsResult calculateComponentDimensions(Set<String> component,
                                                                      Map<String, List<ModData>> cageModsMap, String firstCageId)
        {
            double totalLength = 0;
            double totalWidth = 0;
            double totalHeight = 0;
            double totalSqft = 0;


            // Collect all cages in component with their mods
            List<Cage> cagesInComponent = component.stream()
                    .map(this::findCageById)
                    .filter(Objects::nonNull)
                    .toList();

            // Calculate total dimensions
            for (Cage cage : cagesInComponent)
            {
                List<ModData> mods = cageModsMap.getOrDefault(cage.getObjectId(), new ArrayList<>());
                Rack rack = findRackByCageId(cage.getObjectId());
                RackTypesForm rackType = getRackType(rack.getType().getRowId());


                // Initialize with base dimensions
                double baseLength = rackType.getLength();
                double baseWidth = rackType.getWidth();
                double baseHeight = rackType.getHeight();


                // Get base dimensions for this cage
                double cageLength = baseLength;
                double cageWidth = baseWidth;
                double cageHeight = baseHeight;

                // Apply extensions
                boolean hasExtension = mods.stream().anyMatch(mod -> mod.getModification().equals(ModTypes.Extension));
                boolean hasSqueezeBack = mods.stream().anyMatch(mod -> mod.getModification().equals(ModTypes.SqueezeBack));
                if (hasExtension)
                {
                    totalSqft += 2;
                }
                if(hasSqueezeBack){
                    totalSqft -= 0.52;
                }

                // first cage in sequence should add its cage dimensions and ignore width + height + length modifiers between other cages
                if (firstCageId.equals(cage.getObjectId()))
                {
                    totalLength += cageLength;
                    totalWidth += cageWidth;
                    totalHeight += cageHeight;
                    continue;
                }

                // add other cages dimensions to the first cage total.
                boolean hasCTunnelOrNoDivider = mods.stream().anyMatch(mod -> mod.getModification().equals(ModTypes.CTunnel) || mod.getModification().equals(ModTypes.NoDivider));
                if (hasCTunnelOrNoDivider)
                {
                    totalWidth += cageWidth;
                }

                boolean hasNoFloor = mods.stream().anyMatch(mod -> mod.getModification().equals(ModTypes.NoFloor));
                if (hasNoFloor)
                {
                    totalHeight += cageHeight;
                }
            }
            // calculate square foot at the end after all cages in the group are scanned. we add to the sqft from extensions.
            totalSqft += (totalLength / 12) * (totalWidth / 12);

            return new CombinedDimensionsResult(
                    totalLength,
                    totalWidth,
                    totalHeight,
                    totalSqft
            );
        }

        private Rack findRackByCageId(String cageId)
        {
            for (RackGroup rackGroup : this.room.getRackGroups())
            {
                for (Rack rack : rackGroup.getRacks())
                {
                    for (Cage cage : rack.getCages())
                    {
                        if (cage.getObjectId().equals(cageId))
                        {
                            return rack;
                        }
                    }
                }
            }
            return null;
        }

        private static class CombinedDimensionsResult
        {
            double length, width, height, sqft;

            CombinedDimensionsResult(double length, double width, double height, double sqft)
            {
                this.length = length;
                this.width = width;
                this.height = height;
                this.sqft = sqft;
            }
        }


        public BundledForms submitRoom()
        {
            BundledForms bundledForms = new BundledForms();

            // Generate new history ID
            String historyId = UUID.randomUUID().toString().toUpperCase();
            Date newEndAndStartDate = new Date();

            // Handle room history
            submitRoomHistory(historyId, bundledForms, newEndAndStartDate);

            if (this.isTemplate)
            {
                // Handle template layout
                submitTemplateLayout(historyId, bundledForms);
            }
            else
            {
                // Handle real room
                getCageDims();
                submitRealRoom(historyId, bundledForms);
            }

            if (!this.room.getName().equals(prevRoomName) && this.isTemplate)
            {
                submitRoomNameChange(bundledForms);
            }

            return bundledForms;
        }

        private void submitRoomNameChange(BundledForms bundledForms)
        {
            UserSchema ehrLookupsSchema = QueryService.get().getUserSchema(this.userId, this.containerId, "ehr_lookups");

            TableInfo roomsTable = ehrLookupsSchema.getTable("rooms");
            SimpleFilter roomFilter = new SimpleFilter();
            roomFilter.addCondition(FieldKey.fromString("room"), this.prevRoomName, CompareType.EQUAL);
            TableSelector roomSelector = new TableSelector(roomsTable, roomFilter, null);
            Map<String, Object> result = roomSelector.getMap();

            result.put("room", this.room.getName());
            bundledForms.setEhrRoomsForm(result);
        }

        private void submitRoomHistory(String historyId, BundledForms bundledForms, Date newEndAndStartDate)
        {

            // 1. get row in allHistory to end the current room. Only close the previous if the new is not in progress
            AllHistoryForm allHistoryToEnd = null;
            if(this.status == 1){
                allHistoryToEnd = endPreviousAllHistory(this.room.getName(), newEndAndStartDate);
            }

            // 2. Create new all history record
            AllHistoryForm allHistoryToStart = startNewAllHistory(this.room.getName(), this.isTemplate, newEndAndStartDate, historyId, this.status);
            bundledForms.setNewAllHistoryForm(allHistoryToStart);
            if (allHistoryToEnd != null)
            {
                bundledForms.setPrevAllHistoryForm(allHistoryToEnd);
            }

            // Create RoomHistoryForm
            RoomHistoryForm roomHistoryForm = new RoomHistoryForm();
            roomHistoryForm.setHistoryId(historyId);
            roomHistoryForm.setScale(this.room.getLayoutData().getScale());
            roomHistoryForm.setBorderWidth(this.room.getLayoutData().getBorderWidth());
            roomHistoryForm.setBorderHeight(this.room.getLayoutData().getBorderHeight());
            bundledForms.setRoomHistoryForm(roomHistoryForm);
        }

        private void submitTemplateLayout(String historyId, BundledForms bundledForms)
        {
            ArrayList<TemplateLayoutHistoryForm> templateForms = new ArrayList<>();

            // Process rack groups
            for (RackGroup rackGroup : this.room.getRackGroups())
            {

                // Process racks in this group
                for (Rack rack : rackGroup.getRacks())
                {
                    // Process cages in this rack
                    if (rack.getCages() != null)
                    {
                        for (Cage cage : rack.getCages())
                        {
                            TemplateLayoutHistoryForm form = new TemplateLayoutHistoryForm();
                            form.setHistoryId(historyId);
                            form.setRackGroup(findLastNumberAfterDash(rackGroup.getGroupId()));
                            form.setGroupRotation(rackGroup.getRotation());
                            form.setRack(rack.getItemId());
                            form.setCage(findLastNumberAfterDash(cage.getCageNum()));
                            form.setObjectType(rack.getType().getEffectiveRackType().getNumericValue());
                            form.setExtraContext(cage.getExtraContext() != null ?
                                    toJson(cage.getExtraContext()) : null);
                            form.setxCoord(rackGroup.getX() + rack.getX() + cage.getX());
                            form.setyCoord(rackGroup.getY() + rack.getY() + cage.getY());
                            templateForms.add(form);
                        }
                    }
                }
            }

            // Process room objects
            if (this.room.getObjects() != null)
            {
                for (RoomObject object : this.room.getObjects())
                {
                    TemplateLayoutHistoryForm form = new TemplateLayoutHistoryForm();
                    form.setHistoryId(historyId);
                    form.setRackGroup(null); // rack_group is null for objects
                    form.setRack(null); // rack is null for objects
                    form.setCage(null); // cage is null for objects
                    form.setObjectType(object.getType().getNumericValue()); // object_type
                    form.setExtraContext(object.getExtraContext() != null ?
                            toJson(object.getExtraContext()) : null);
                    form.setxCoord(object.getX());
                    form.setyCoord(object.getY());
                    templateForms.add(form);
                }
            }

            bundledForms.setTemplateLayoutHistoryForm(templateForms);
        }

        private void submitRealRoom(String historyId, BundledForms bundledForms)
        {

            // Handle layout history
            ArrayList<LayoutHistoryForm> layoutForms = new ArrayList<>();
            //ArrayList<RacksForm> racksToInsertList = new ArrayList<>();
            //ArrayList<CagesForm> cagesToInsertList = new ArrayList<>();
            ArrayList<GhostCagesForm> ghostCagesToInsertList = new ArrayList<>();
            ArrayList<GhostRacksForm> ghostRacksToInsertList = new ArrayList<>();
            Map<String,Map<String, Object>> cagesExtraContextMap = new HashMap<>();
            //ArrayList<RacksForm> racksToUpdateList = new ArrayList<>();
            //ArrayList<CagesForm> cagesToUpdateList = new ArrayList<>();
            Map<String,Map<String, Object>> prevCagesExtraContextMap = new HashMap<>();
            CageHistoryFormWithContext cageHistoryFormWithContext = new CageHistoryFormWithContext();
            RackHistoryFormWithContext rackHistoryFormWithContext = new RackHistoryFormWithContext();
            ArrayList<RackHistoryForm> rackHistoryToInsertList = new ArrayList<>();
            Map<String,Map<String, Object>> racksExtraContextMap = new HashMap<>();
            ArrayList<CageHistoryForm> cageHistoryToInsertList = new ArrayList<>();

            // Gets a list of racks in room before this save, compare with new racks,
            // set old racks to null room since they were taken out.
            ArrayList<RacksForm> racksInRoomBeforeList = getRacksInRoom(this.room.getName());


            // Process rack groups
            for (RackGroup rackGroup : this.room.getRackGroups())
            {
                // Process racks in this group
                for (Rack rack : rackGroup.getRacks())
                {
                    // Ghost Racks
                    if(rack.getType().getRackType() == RackTypes.GHOSTCAGE){
                        for (Cage cage : rack.getCages())
                        {
                            GhostCagesForm newGhostCage = new GhostCagesForm();
                            // Always generate a new UUID for cage objects to prevent duplicates from being submitted.
                            String newObjId = UUID.randomUUID().toString().toUpperCase();
                            cage.setObjectId(newObjId);
                            cage.setSvgId(RackTypes.getSvgName(rack.getType().getRackType()) + "_" + newObjId);
                            newGhostCage.setCageObjectId(newObjId);
                            newGhostCage.setPositionId(cage.getPositionId());
                            newGhostCage.setRackGroup(findLastNumberAfterDash(rackGroup.getGroupId()));
                            newGhostCage.setRackObjectId(rack.getObjectId());
                            newGhostCage.setGroupRotation(rackGroup.getRotation());
                            newGhostCage.setCage(findLastNumberAfterDash(cage.getCageNum()));
                            ghostCagesToInsertList.add(newGhostCage);
                        }
                        RackHistoryForm rackHistoryForm = new RackHistoryForm();
                        GhostRacksForm newGhostRack = new GhostRacksForm();

                        rackHistoryForm.setHistoryId(historyId);
                        rackHistoryForm.setRoom(this.room.getName());
                        rackHistoryForm.setGhostObjectId(rack.getObjectId());
                        newGhostRack.setObjectid(rack.getObjectId());

                        ghostRacksToInsertList.add(newGhostRack);
                        rackHistoryToInsertList.add(rackHistoryForm);
                        continue;
                    }
                    // Check if this is a new real rack that needs to be added to racks table
                    if (rack.getIsNew() && !rack.getType().isDefault())
                    {
                        // This is a new real rack - add to racks table
                        RackHistoryForm rackHistoryForm = new RackHistoryForm();
                        String newRackObjId = UUID.randomUUID().toString().toUpperCase();
                        Map<String, Object> racksExtraContext = new HashMap<>();

                        rackHistoryForm.setHistoryId(historyId);
                        rackHistoryForm.setRoom(this.room.getName());
                        rackHistoryForm.setObjectId(newRackObjId);

                        racksExtraContext.put("rackId", rack.getItemId());
                        racksExtraContext.put("rackType", rack.getType().getRowId());

                        racksExtraContextMap.put(newRackObjId, racksExtraContext);
                        rackHistoryToInsertList.add(rackHistoryForm);

                        // Get cage dimensions from rack_types table
                        RackTypesForm rackType = getRackType(rack.getType().getRowId());
                        if (rackType != null && rack.getCages() != null)
                        {
                            // Add cages to cages table
                            for (Cage cage : rack.getCages())
                            {
                                CageHistoryForm newCageHistory = new CageHistoryForm();
                                Map<String, Object> cageExtraContext = new HashMap<>();
                                Map<String, Double> cageDims = this.cageDims.get(cage.getCageNum());

                                newCageHistory.setCageNumber(findLastNumberAfterDash(cage.getCageNum()));
                                newCageHistory.setCage(cage.getObjectId());
                                newCageHistory.setGroupRotation(rackGroup.getRotation());
                                newCageHistory.setRackGroup(findLastNumberAfterDash(rackGroup.getGroupId()));
                                newCageHistory.setLength(cageDims.get("length"));
                                newCageHistory.setWidth(cageDims.get("width"));
                                newCageHistory.setHeight(cageDims.get("height"));
                                newCageHistory.setSqft(cageDims.get("sqft"));

                                cageExtraContext.put("rack", newRackObjId);
                                cageExtraContext.put("positionId", cage.getPositionId());

                                cagesExtraContextMap.put(cage.getObjectId(), cageExtraContext);
                                cageHistoryToInsertList.add(newCageHistory);
                            }
                        }
                    }
                    else if (!rack.getIsNew() && !rack.getType().isDefault())
                    {
                        // This is an existing real rack that needs to be updated
                        // Fetch previous rack data
                        RackHistoryForm newRackHistory = new RackHistoryForm();

                        newRackHistory.setObjectId(rack.getObjectId());
                        newRackHistory.setRoom(this.room.getName());
                        newRackHistory.setHistoryId(historyId);
                        rackHistoryToInsertList.add(newRackHistory);

                        // Remove the racks in the before list if they appear in the current room. This will give a final list
                        // of racks that were removed. (appears in before but not in new)
                        racksInRoomBeforeList.removeIf(rackBefore -> rackBefore.getObjectId().equals(rack.getObjectId()));

                        // Get cage dimensions from rack_types table for existing rack
                        RackTypesForm rackType = getRackType(rack.getType().getRowId());
                        if (rackType != null && rack.getCages() != null)
                        {
                            // Update existing cages with new data
                            for (Cage cage : rack.getCages())
                            {
                                Map<String, Object> cageExtraContext = new HashMap<>();
                                CageHistoryForm newCageHistory = new CageHistoryForm();
                                //CagesForm prevCagesForm = getCageForm(cage.getObjectId());
                                Map<String, Double> cageDims = this.cageDims.get(cage.getCageNum());

                                newCageHistory.setHistoryId(historyId);
                                newCageHistory.setCageNumber(findLastNumberAfterDash(cage.getCageNum()));
                                newCageHistory.setCage(cage.getObjectId());
                                newCageHistory.setGroupRotation(rackGroup.getRotation());
                                newCageHistory.setRackGroup(findLastNumberAfterDash(rackGroup.getGroupId()));
                                newCageHistory.setLength(cageDims.get("length"));
                                newCageHistory.setWidth(cageDims.get("width"));
                                newCageHistory.setHeight(cageDims.get("height"));
                                newCageHistory.setSqft(cageDims.get("sqft"));

                                cageExtraContext.put("rack", rack.getObjectId());
                                cageExtraContext.put("positionId", cage.getPositionId());

                                cagesExtraContextMap.put(cage.getObjectId(), cageExtraContext);
                                cageHistoryToInsertList.add(newCageHistory);

                            }
                        }
                    }
                }
            }

            // if we have racks to remove. Prepare cleanup for trigger script on rack_history.
            if(!racksInRoomBeforeList.isEmpty()){
                Map<String, Object> racksExtraContext = new HashMap<>();
                ArrayList<Map<String, Object>> racksToRemove = new ArrayList<>();
                racksInRoomBeforeList.forEach(racksForm -> {
                    Map<String, Object> rackToRemove = new HashMap<>();
                    rackToRemove.put("objectid", racksForm.getObjectId());
                    if(this.prevRackCondition != null){
                        rackToRemove.put("prevCondition", this.prevRackCondition.getValue());
                    }
                    racksToRemove.add(rackToRemove);
                });
                racksExtraContext.put("racksToRemoveFromRoom", racksToRemove);
                racksExtraContextMap.put("racksToRemoveFromRoom", racksExtraContext);

            }

            // Process cages in this rack for layout history
            for (RackGroup rackGroup : this.room.getRackGroups())
            {
                for (Rack rack : rackGroup.getRacks())
                {
                    if (rack.getCages() != null)
                    {
                        for (Cage cage : rack.getCages())
                        {
                            LayoutHistoryForm form = new LayoutHistoryForm();
                            form.setHistoryId(historyId);
                            form.setCage(cage.getObjectId()); // cage ID
                            form.setObjectType(rack.getType().getEffectiveRackType().getNumericValue());
                            form.setExtraContext(cage.getExtraContext() != null ?
                                    toJson(cage.getExtraContext()) : null);
                            form.setxCoord(rackGroup.getX() + rack.getX() + cage.getX());
                            form.setyCoord(rackGroup.getY() + rack.getY() + cage.getY());
                            layoutForms.add(form);
                        }
                    }
                }
            }

            // Process room objects
            if (this.room.getObjects() != null)
            {
                for (RoomObject object : this.room.getObjects())
                {
                    LayoutHistoryForm form = new LayoutHistoryForm();
                    form.setHistoryId(historyId);
                    form.setCage(null); // cage is null for objects
                    form.setObjectType(object.getType().getNumericValue()); // object_type
                    form.setExtraContext(object.getExtraContext() != null ?
                            toJson(object.getExtraContext()) : null);
                    form.setxCoord(object.getX());
                    form.setyCoord(object.getY());

                    layoutForms.add(form);
                }
            }
            cageHistoryFormWithContext.setCageHistoryForm(cageHistoryToInsertList);
            cageHistoryFormWithContext.setExtraContext(cagesExtraContextMap);
            rackHistoryFormWithContext.setRackHistoryForms(rackHistoryToInsertList);
            rackHistoryFormWithContext.setExtraContext(racksExtraContextMap);

            bundledForms.setCageHistoryFormWithContext(cageHistoryFormWithContext);
            bundledForms.setRackHistoryFormWithContext(rackHistoryFormWithContext);

            bundledForms.setLayoutHistoryForm(layoutForms);
            bundledForms.setNewGhostCagesForm(ghostCagesToInsertList);
            bundledForms.setNewGhostRacksForm(ghostRacksToInsertList);

            // Handle cage modifications history
            submitCageModificationsHistory(historyId, bundledForms);
        }

        private void submitCageModificationsHistory(String historyId, BundledForms bundledForms)
        {
            ArrayList<CageModificationHistoryForm> cageModForms = new ArrayList<>();

            for (RackGroup rackGroup : this.room.getRackGroups())
            {
                for (Rack rack : rackGroup.getRacks())
                {
                    if(rack.getType().getRackType() == RackTypes.GHOSTCAGE){
                        continue;
                    }
                    if (rack.getCages() != null)
                    {
                        for (Cage cage : rack.getCages())
                        {
                            List<ModData> cageMod = new ArrayList<>();
                            if (this.roomMods != null)
                            {
                                cageMod = this.roomMods.stream()
                                        .filter(mod ->
                                                mod.getCage().equals(cage.getObjectId())
                                                        && mod.getRack().equals(rack.getObjectId()))
                                        .toList();
                            }

                            if (!cageMod.isEmpty())
                            {
                                cageMod.forEach(mod -> {
                                    CageModificationHistoryForm newModHistoryRow = new CageModificationHistoryForm();
                                    newModHistoryRow.setHistoryId(historyId);
                                    newModHistoryRow.setModId(mod.getModId());
                                    newModHistoryRow.setParentModId(mod.getParentModId());
                                    newModHistoryRow.setModification(mod.getModification().toString());
                                    newModHistoryRow.setLocation(mod.getLocation().toInt());
                                    newModHistoryRow.setSubId(mod.getSubId());
                                    newModHistoryRow.setCage(cage.getObjectId());
                                    // Add data to cage modifications history
                                    cageModForms.add(newModHistoryRow);
                                });
                            }
                        }
                    }
                }
            }

            bundledForms.setCageModificationHistoryForm(cageModForms);
        }

        private String toJson(Map<String, Object> map)
        {
            try
            {
                ObjectMapper mapper = new ObjectMapper();
                return mapper.writeValueAsString(map);
            }
            catch (Exception e)
            {
                throw new RuntimeException("Failed to convert map to JSON", e);
            }
        }
    }

}