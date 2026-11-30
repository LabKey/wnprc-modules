/*
 *
 *  * Copyright (c) 2026 Board of Regents of the University of Wisconsin System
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
import { ActionURL, Filter, Query } from '@labkey/api';
import { labkeyActionSelectWithPromise } from './labkeyActions';
import { EHRCageMods } from '../types/homeTypes';
import {
    AnimalInCage,
    AnimalWeightInfo, CageClassRecord,
    CageData,
    CageHistoryData,
    CageNumber,
    GhostCageData,
    RackData
} from '../types/typings';
import { parseRoomItemNum, zeroPadName } from '../utils/helpers';
import { Option } from '@labkey/components';
import { ConditionCode, ConditionTypes, HousingFormData, HousingTransferData } from '../types/housingFormTypes';
import dayjs, { Dayjs } from 'dayjs';

let allCageModsPromise: Promise<EHRCageMods[]> | null = null;
let allRackTypesPromise: Promise<any[]> | null = null;
let cachedCageSizeReq: CageClassRecord[] | null = null;
let cageSizeReqPromise: Promise<CageClassRecord[]> | null = null;

export const fetchAllCageMods = async (): Promise<EHRCageMods[]> => {
    if (!allCageModsPromise) {
        const config: Query.SelectRowsOptions = {
            schemaName: 'cageui',
            queryName: 'cage_modifications',
            columns: [],
            filterArray: []
        };
        allCageModsPromise = labkeyActionSelectWithPromise(config)
            .then((res) => {
                if (res?.rows?.length) {
                    return res.rows as EHRCageMods[];
                }
                console.error('Error cageui modifications', res);
                allCageModsPromise = null;
                return [];
            })
            .catch((err) => {
                allCageModsPromise = null;
                throw err;
            });
    }
    return allCageModsPromise;
};

export const fetchRackTypes = async (): Promise<any[]> => {
    if (!allRackTypesPromise) {
        const config: Query.SelectRowsOptions = {
            schemaName: 'cageui',
            queryName: 'rack_types',
            columns: ['rowid', 'type', 'displayName', 'size', 'manufacturer/value', 'manufacturer/title', 'stationary']
        };
        allRackTypesPromise = labkeyActionSelectWithPromise(config)
            .then((res) => {
                if (res?.rows) {
                    return res.rows;
                }
                allRackTypesPromise = null;
                return [];
            })
            .catch((err) => {
                allRackTypesPromise = null;
                throw err;
            });
    }
    return allRackTypesPromise;
};

export const cageModLookup = async (columns: string[], filterArray: Filter.IFilter[]): Promise<EHRCageMods[]> => {
    if ((!columns || columns.length === 0) && (!filterArray || filterArray.length === 0)) {
        return fetchAllCageMods();
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'cage_modifications',
        columns: columns,
        filterArray: filterArray
    };
    const res = await labkeyActionSelectWithPromise(config);

    if (res.rows.length !== 0) {
        return res.rows as EHRCageMods[];
    } else {
        console.error('Error cageui modifications', res);
    }
};

export const fetchCageHistory = async (historyid: string, cage: string): Promise<CageHistoryData> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'cage_history',
        filterArray: [
            Filter.create('historyid', historyid, Filter.Types.EQUAL),
            Filter.create('cage', cage, Filter.Types.EQUAL)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if (res.rows.length === 1) {
            return {
                rowid: res.rows[0].rowid,
                historyId: res.rows[0].historyid,
                cage: res.rows[0].cage,
                rackGroup: res.rows[0].rack_group,
                groupRotation: res.rows[0].group_rotation,
                cageNum: res.rows[0].cage_number,
                height: res.rows[0].height,
                length: res.rows[0].length,
                width: res.rows[0].width,
                sqft: res.rows[0].sqft,
            };
        } else {
            throw new Error('Error fetching cage history data');
        }
    }
    catch (e) {
        throw new Error('Error fetching cage history data: ' + (e as Error).message);
    }
};

export const fetchCage = async (objectId: string): Promise<CageData> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'cages',
        filterArray: [Filter.create('objectid', objectId, Filter.Types.EQUAL)]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if (res.rows.length === 1) {
            return {
                rowid: res.rows[0].rowid,
                positionId: res.rows[0].positionid,
                objectId: res.rows[0].objectid,
                rack: res.rows[0].rack,
                cageNum: res.rows[0].cage_number,
                width: res.rows[0].width,
                height: res.rows[0].height,
                length: res.rows[0].length,
                sqft: res.rows[0].sqft,
            };
        } else {
            throw new Error('Error fetching cage history data');
        }
    }
    catch (e) {
        throw new Error('Error fetching cage history data: ' + (e as Error).message);
    }
};

export const fetchGhostCage = async (objectId: string): Promise<GhostCageData> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'ghost_cages',
        filterArray: [Filter.create('cage_objectid', objectId, Filter.Types.EQUAL)]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if (res.rows.length === 1) {
            return {
                rowid: res.rows[0].rowid,
                cageObjId: res.rows[0].cage_objectid,
                positionId: res.rows[0].positionid,
                rackGroup: res.rows[0].rack_group,
                rack: 0,
                rackObjId: res.rows[0].rack_objectid,
                groupRotation: res.rows[0].group_rotation,
                cage: res.rows[0].cage,
            };
        } else {
            throw new Error('Error fetching ghost cage data');
        }
    }
    catch (e) {
        throw new Error('Error fetching ghost cage data: ' + (e as Error).message);
    }
};

export const fetchRack = async (objectId: string): Promise<RackData> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'racks',
        filterArray: [Filter.create('objectid', objectId, Filter.Types.EQUAL)]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);

        if (res.rows.length === 1) {
            return {
                rowid: res.rows[0].rowid,
                objectId: res.rows[0].objectid,
                rackId: res.rows[0].rackid,
                room: res.rows[0].room,
                rackType: res.rows[0].rack_type,
                condition: res.rows[0].condition,
            };
        } else {
            throw new Error('Error fetching cage history data');
        }
    }
    catch (e) {
        throw new Error('Error fetching cage history data: ' + (e as Error).message);
    }
};

export const findAnimalsInCage = async (cage: string): Promise<AnimalInCage[]> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsCurLocationNew',
        columns: ['id', 'remark'],
        filterArray: [
            Filter.create('cage', cage, Filter.Types.EQUAL)]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const animalsInCage: AnimalInCage[] = [];
        if (res.rows.length > 0) {
            res.rows.forEach(r => {
                animalsInCage.push({
                    id: r.id,
                    remark: r.remark
                })
            });
        }
        return animalsInCage;
    }
    catch (e) {
        throw new Error('Error fetching animals in cage: ' + (e as Error).stack);
    }
}

export interface RealCageMetadata {
    cageHistory: CageHistoryData;
    cageData: CageData;
    rackData: RackData;
}

export const fetchRealCagingMetadataBatch = async (
    historyId: string,
    abortSignal?: AbortSignal
): Promise<Map<string, RealCageMetadata>> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'cage_history',
        columns: [
            'rowid', 'historyid', 'cage', 'rack_group', 'group_rotation', 'cage_number',
            'height', 'length', 'width', 'sqft',
            'cage/rowid', 'cage/positionid', 'cage/objectid', 'cage/rack', 'cage/cage_number',
            'cage/width', 'cage/height', 'cage/length', 'cage/sqft',
            'cage/rack/rowid', 'cage/rack/objectid', 'cage/rack/rackid', 'cage/rack/room',
            'cage/rack/rack_type', 'cage/rack/condition'
        ],
        filterArray: [Filter.create('historyid', historyId, Filter.Types.EQUAL)]
    };

    const res = await labkeyActionSelectWithPromise(config, abortSignal);
    const metadataMap = new Map<string, RealCageMetadata>();

    if (res?.rows?.length) {
        res.rows.forEach((row: any) => {
            const cageObjId = row.cage ?? row['cage/objectid'];
            const rackObjId = row['cage/rack/objectid'] ?? row['cage/rack'];
            if (!cageObjId || !row['cage/objectid'] || !rackObjId) {
                return;
            }

            metadataMap.set(cageObjId, {
                cageHistory: {
                    rowid: row.rowid,
                    historyId: row.historyid,
                    cage: cageObjId,
                    rackGroup: row.rack_group,
                    groupRotation: row.group_rotation,
                    cageNum: row.cage_number,
                    height: row.height,
                    length: row.length,
                    width: row.width,
                    sqft: row.sqft,
                },
                cageData: {
                    rowid: row['cage/rowid'],
                    positionId: row['cage/positionid'],
                    objectId: row['cage/objectid'],
                    rack: row['cage/rack'],
                    cageNum: row['cage/cage_number'],
                    width: row['cage/width'],
                    height: row['cage/height'],
                    length: row['cage/length'],
                    sqft: row['cage/sqft'],
                },
                rackData: {
                    rowid: row['cage/rack/rowid'],
                    objectId: rackObjId,
                    rackId: row['cage/rack/rackid'],
                    room: row['cage/rack/room'],
                    rackType: row['cage/rack/rack_type'],
                    condition: row['cage/rack/condition'],
                }
            });
        });
    }

    return metadataMap;
};

export const fetchGhostCagesBatch = async (
    objectIds: string[],
    abortSignal?: AbortSignal
): Promise<Map<string, GhostCageData>> => {
    const ghostMap = new Map<string, GhostCageData>();
    const uniqueIds = Array.from(new Set(objectIds.filter(Boolean)));
    if (uniqueIds.length === 0) {
        return ghostMap;
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'ghost_cages',
        method: 'POST',
        filterArray: [Filter.create('cage_objectid', uniqueIds, Filter.Types.IN)]
    };

    const res = await labkeyActionSelectWithPromise(config, abortSignal);
    if (res?.rows?.length) {
        res.rows.forEach((row: any) => {
            ghostMap.set(row.cage_objectid, {
                rowid: row.rowid,
                cageObjId: row.cage_objectid,
                positionId: row.positionid,
                rackGroup: row.rack_group,
                rack: 0,
                rackObjId: row.rack_objectid,
                groupRotation: row.group_rotation,
                cage: row.cage,
            });
        });
    }

    return ghostMap;
};

export const findAnimalsInCagesBatch = async (
    cages: string[],
    abortSignal?: AbortSignal
): Promise<Map<string, AnimalInCage[]>> => {
    const animalsMap = new Map<string, AnimalInCage[]>();
    const uniqueCages = Array.from(new Set(cages.filter(Boolean)));
    if (uniqueCages.length === 0) {
        return animalsMap;
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsCurLocationNew',
        method: 'POST',
        columns: ['id', 'remark', 'cage'],
        filterArray: [Filter.create('cage', uniqueCages, Filter.Types.IN)]
    };

    const res = await labkeyActionSelectWithPromise(config, abortSignal);
    if (res?.rows?.length) {
        res.rows.forEach((r: any) => {
            const cageKey = r.cage;
            if (!cageKey) return;
            const list = animalsMap.get(cageKey) || [];
            list.push({
                id: r.id,
                remark: r.remark
            });
            animalsMap.set(cageKey, list);
        });
    }

    return animalsMap;
};

export const fetchConditionCodes = async (): Promise<ConditionCode[]> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'ehr_lookups',
        queryName: 'housing_condition_codes',
        filterArray: [
            Filter.create('date_disabled', null, Filter.Types.ISBLANK)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const codes: ConditionCode[] = res.rows.map(row => {
            return {
                label: `${row.value} - ${row.title}`,
                value: row.value.toString(),
                type: row.category
            };
        });
        return codes;
    } catch (e) {
        console.error('Error fetching condition codes:', e);
    }
};

export const fetchCurrentCageMods = async (cageId: string): Promise<string[]> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'currentCageMods',
        filterArray: [
            Filter.create('cage', cageId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        return res.rows.map(row => (row.modification));
    } catch (e) {
        console.error('Error fetching condition codes:', e);
        return [];
    }
};

export const fetchHousingForm = async (lsid: string): Promise<any> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'housing_test',
        columns: ['Id', 'date', 'enddate', 'room','room/rowid', 'cageNew', 'cageNew/cage_number',
            'condNew', 'condNew/special_condition','condNew/pair_condition','condNew/cage_condition','condNew/social_condition',
            'condNew/special_condition/title','condNew/pair_condition/title','condNew/cage_condition/title','condNew/social_condition/title',
            'condNew/special_condition/category','condNew/pair_condition/category','condNew/cage_condition/category','condNew/social_condition/category',
            'reason', 'project', 'remark', 'performedby', 'ejacConfirmed', 'taskid', 'lsid'],
        filterArray: [
            Filter.create('lsid', lsid, Filter.Types.EQUAL)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        console.log("Housing Res: ", res);
        if(res.rowCount === 1){
            return res.rows[0];
        }
    } catch (e) {
        console.error('Error fetching condition codes:', e);
        return null;
    }
};

export const fetchHousingByTaskId = async (taskId: string): Promise<any[]> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'housing_test',
        columns: [
            'Id', 'date', 'enddate', 'room', 'room/rowid', 'cageNew', 'cageNew/cage_number',
            'condNew', 'condNew/special_condition', 'condNew/pair_condition', 'condNew/cage_condition', 'condNew/social_condition',
            'condNew/special_condition/title', 'condNew/pair_condition/title', 'condNew/cage_condition/title', 'condNew/social_condition/title',
            'condNew/special_condition/category', 'condNew/pair_condition/category', 'condNew/cage_condition/category', 'condNew/social_condition/category',
            'reason', 'project', 'remark', 'performedby', 'ejacConfirmed', 'taskid', 'lsid'
        ],
        filterArray: [
            Filter.create('taskid', taskId, Filter.Types.EQUAL)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        console.log("Housing Res by TaskId: ", res);
        if (res && res.rows && res.rows.length > 0) {
            return res.rows;
        }
        return [];
    } catch (e) {
        console.error('Error fetching housing records by taskid:', e);
        return [];
    }
};

/**
 * Fetches cage size requirements by weight from ehr_lookups.cageclass.
 * Columns: low (Min weight), high (Max weight), sqft (Required SQFT), height (Required height).
 *
 * @param abortSignal Optional AbortSignal for query cancellation
 */
export const fetchCageSizeReq = async (abortSignal?: AbortSignal): Promise<CageClassRecord[]> => {
    if (abortSignal?.aborted) {
        throw new DOMException('Aborted', 'AbortError');
    }
    if (cachedCageSizeReq) {
        return cachedCageSizeReq;
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'ehr_lookups',
        queryName: 'cageclass',
        columns: ['low', 'high', 'sqft', 'height'],
        sort: 'low'
    };

    try {
        if (!cageSizeReqPromise) {
            cageSizeReqPromise = labkeyActionSelectWithPromise(config)
                .then(res => {
                    if (res.rows && res.rows.length > 0) {
                        cachedCageSizeReq = res.rows.map(row => ({
                            low: row.low !== null && row.low !== undefined ? parseFloat(row.low) : 0,
                            high: row.high !== null && row.high !== undefined ? parseFloat(row.high) : 0,
                            sqft: row.sqft !== null && row.sqft !== undefined ? parseFloat(row.sqft) : 0,
                            height: row.height !== null && row.height !== undefined ? parseFloat(row.height) : 0
                        }));
                        return cachedCageSizeReq;
                    }
                    cageSizeReqPromise = null;
                    return [];
                })
                .catch(err => {
                    cageSizeReqPromise = null;
                    throw err;
                });
        }
        return await cageSizeReqPromise;
    } catch (e) {
        console.error('Error fetching cageclass data:', e);
        return [];
    }
};

export const fetchCageDimensionsBatch = async (
    cageObjectIds: string[],
    abortSignal?: AbortSignal
): Promise<Map<string, { sqft: number | null; height: number | null }>> => {
    const dimsMap = new Map<string, { sqft: number | null; height: number | null }>();
    const uniqueIds = Array.from(new Set(cageObjectIds.filter(Boolean)));
    if (uniqueIds.length === 0) {
        return dimsMap;
    }

    const layoutChangeId: string = ActionURL.getParameter("historyId");
    if (layoutChangeId) {
        const historyConfig: Query.SelectRowsOptions = {
            schemaName: 'cageui',
            queryName: 'cage_history',
            method: 'POST',
            columns: ['cage_number', 'sqft', 'height', 'cage/objectid'],
            filterArray: [
                Filter.create('historyid', layoutChangeId, Filter.Types.EQUAL),
                Filter.create('cage/objectid', uniqueIds, Filter.Types.IN)
            ]
        };

        try {
            const histRes = await labkeyActionSelectWithPromise(historyConfig, abortSignal);
            if (histRes?.rows?.length) {
                histRes.rows.forEach((row: any) => {
                    const id = row['cage/objectid'];
                    if (id) {
                        dimsMap.set(id, {
                            sqft: row.sqft !== null && row.sqft !== undefined ? parseFloat(row.sqft) : null,
                            height: row.height !== null && row.height !== undefined ? parseFloat(row.height) : null
                        });
                    }
                });
            }
        } catch (e) {
            console.error('Error fetching cage dimensions batch from cage_history:', e);
        }
    }

    const remainingIds = uniqueIds.filter(id => !dimsMap.has(id));
    if (remainingIds.length > 0) {
        const config: Query.SelectRowsOptions = {
            schemaName: 'cageui',
            queryName: 'cages',
            method: 'POST',
            columns: ['objectid', 'cage_number', 'sqft', 'height'],
            filterArray: [
                Filter.create('objectid', remainingIds, Filter.Types.IN)
            ]
        };

        try {
            const res = await labkeyActionSelectWithPromise(config, abortSignal);
            if (res?.rows?.length) {
                res.rows.forEach((row: any) => {
                    if (row.objectid) {
                        dimsMap.set(row.objectid, {
                            sqft: row.sqft !== null && row.sqft !== undefined ? parseFloat(row.sqft) : null,
                            height: row.height !== null && row.height !== undefined ? parseFloat(row.height) : null
                        });
                    }
                });
            }
        } catch (e) {
            console.error('Error fetching cage dimensions batch:', e);
        }
    }

    return dimsMap;
};

/**
 * Fetches cage dimensions (SQFT and height) from cageui.cages table via 'rack/rack_type/sqft' and 'rack/rack_type/height'.
 * Falls back to cage sqft and height if lookup is unavailable.
 *
 * @param cageObjectId The objectId of the cage in cageui.cages
 * @param abortSignal Optional AbortSignal for query cancellation
 */
export const fetchCageDimensions = async (cageObjectId: string, abortSignal?: AbortSignal): Promise<{ sqft: number | null; height: number | null }> => {
    const layoutChangeId: string = ActionURL.getParameter("historyId");
    if (layoutChangeId) {
        const historyConfig: Query.SelectRowsOptions = {
            schemaName: 'cageui',
            queryName: 'cage_history',
            columns: ['cage_number', 'sqft', 'height', 'cage/objectid'],
            filterArray: [
                Filter.create('historyid', layoutChangeId, Filter.Types.EQUAL),
                Filter.create('cage/objectid', cageObjectId, Filter.Types.EQUAL)
            ]
        };

        try {
            const histRes = await labkeyActionSelectWithPromise(historyConfig, abortSignal);
            if (histRes.rows && histRes.rows.length > 0) {
                const row = histRes.rows[0];
                return {
                    sqft: row.sqft !== null && row.sqft !== undefined ? parseFloat(row.sqft) : null,
                    height: row.height !== null && row.height !== undefined ? parseFloat(row.height) : null
                };
            }
        } catch (e) {
            console.error('Error fetching cage dimensions from cage_history:', e);
        }
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'cages',
        columns: ['objectid', 'cage_number', 'sqft', 'height'],
        filterArray: [
            Filter.create('objectid', cageObjectId, Filter.Types.EQUAL)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config, abortSignal);
        if (res.rows && res.rows.length > 0) {
            const row = res.rows[0];
            return {
                sqft: row.sqft !== null && row.sqft !== undefined ? parseFloat(row.sqft) : null,
                height: row.height !== null && row.height !== undefined ? parseFloat(row.height) : null
            };
        }
        return { sqft: null, height: null };
    } catch (e) {
        console.error('Error fetching cage dimensions:', e);
        return { sqft: null, height: null };
    }
};

/**
 * Fetches the IDs of animals currently in a room and cage from study.housing_test.
 *
 * @param room The room identifier/name
 * @param cageObjectId The cage objectId in housing_test (cage column)
 * @param abortSignal Optional AbortSignal for query cancellation
 */
export const fetchAnimalsInActiveHousingCage = async (room: string, cageObjectId: string, abortSignal?: AbortSignal): Promise<string[]> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'housing_test',
        columns: ['Id', 'room', 'cageNew', 'enddate'],
        filterArray: [
            Filter.create('room', room, Filter.Types.EQUAL),
            Filter.create('cageNew', cageObjectId, Filter.Types.EQUAL),
            Filter.create('enddate', null, Filter.Types.ISBLANK)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config, abortSignal);
        if (res.rows && res.rows.length > 0) {
            return res.rows.map(row => row.Id || row.id).filter(Boolean);
        }
        return [];
    } catch (e) {
        console.error('Error fetching animals in ActiveHousingTest cage:', e);
        return [];
    }
};

/**
 * Fetches current weights for a list of animals from study.demographics view "Alive, at center".
 *
 * @param animalIds Array of animal IDs
 * @param abortSignal Optional AbortSignal for query cancellation
 */
export const fetchDemographicsWeights = async (animalIds: string[], abortSignal?: AbortSignal): Promise<AnimalWeightInfo[]> => {
    if (!animalIds || animalIds.length === 0) {
        return [];
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsWeightChange',
        columns: ['Id', 'MostRecentWeight'],
        filterArray: [
            Filter.create('Id', animalIds, Filter.Types.IN)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config, abortSignal);
        const weightMap = new Map<string, number | null>();
        if (res.rows && res.rows.length > 0) {
            res.rows.forEach(row => {
                const id = row.Id || row.id;
                const w = row.MostRecentWeight !== null && row.MostRecentWeight !== undefined ? parseFloat(row.MostRecentWeight) : null;
                weightMap.set(id, w);
            });
        }

        return animalIds.map(id => ({
            id: id,
            weight: weightMap.has(id) ? weightMap.get(id) : null
        }));
    } catch (e) {
        console.error('Error fetching demographics weights:', e);
        return animalIds.map(id => ({ id, weight: null }));
    }
};
