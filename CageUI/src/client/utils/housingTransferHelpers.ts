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


import { Option } from '@labkey/components';
import { fetchCurrentCageMods, fetchHousingForm, fetchHousingByTaskId, findAnimalsInCage } from '../api/popularQueries';
import { ModTypes } from '../types/typings';
import { Filter, Query } from '@labkey/api';
import { labkeyActionSelectWithPromise } from '../api/labkeyActions';
import { ConditionCode, HousingTransferData } from '../types/housingFormTypes';
import dayjs from 'dayjs';
import { EXEMPT_PROJECT_ID } from './constants';

export const getCode = (code: string, options: ConditionCode[]): ConditionCode => {
    return options.find(opt => opt.value === code);
}

export const getCagingCodes = async (id: string): Promise<string[]> => {
    const cagingCodes: string[] = [];
    const mods = await fetchCurrentCageMods(id);

    if(mods.find(m => m === ModTypes.PCDivider)){
        cagingCodes.push("pc");
    }

    if(mods.find(m => m === ModTypes.VCDivider)){
        cagingCodes.push("vc");
    }

    return cagingCodes;
}

export const checkIsMarm = async (id: string): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographics',
        columns: ['species'],
        filterArray: [
            Filter.create('Id', id, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if(res.rows[0].species === 'Marmoset'){
            return true;
        }else{
            return false;
        }
    } catch (e) {
        console.error('Error fetching animal species:', e);
        return false;
    }

}

export const checkIsInfant = async (id: string): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'demographicsInfants',
        columns: ['isInfant'],
        filterArray: [
            Filter.create('Id', id, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        return res.rows[0].isInfant;
    } catch (e) {
        console.error('Error fetching infant status', e);
        return false;
    }

}

export const infantInDestination = async (ids: string[]): Promise<string | null> => {
    const uniqueIds = Array.from(new Set((ids || []).filter(Boolean)));
    if (uniqueIds.length === 0) {
        return null;
    }

    const config: Query.SelectRowsOptions = {
        schemaName: 'cageui',
        queryName: 'demographicsInfants',
        method: 'POST',
        columns: ['Id', 'isInfant'],
        filterArray: [
            Filter.create('Id', uniqueIds, Filter.Types.IN)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const infantRow = res?.rows?.find((row: any) => row.isInfant);
        return infantRow ? (infantRow.Id || infantRow.id || null) : null;
    } catch (e) {
        console.error('Error fetching infant statuses:', e);
        return null;
    }
};

export const checkIsAdopted = async (parentId: string, infantId: string): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsOffspring',
        columns: ['Offspring/parents/sire', 'Offspring/parents/dam'],
        filterArray: [
            Filter.create('Offspring', infantId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if(res.rows[0]['Offspring/parents/sire'] !== parentId && res.rows[0]['Offspring/parents/dam'] !== parentId){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching adoption status', e);
        return false;
    }
}

export const checkIsMale = async (id: string): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographics',
        viewName: 'Alive, At Center',
        columns: ['gender'],
        filterArray: [
            Filter.create('Id', id, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        if(res.rows[0].gender === 'm'){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching adoption status', e);
        return false;
    }
}

// TODO finish this
/*
    This function determines the social code for the following codes (M, F, AM, AF)
 */
export const getSocialCode = async (animalId: string, animalsInCage: string[]): Promise<string | null> => {

    return null;
}

/*
    This function determines if the mother is in the destination animal list
 */
export const checkIsMotherInDest = async (infantId: string, animalsInCage: string[]): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsOffspring',
        columns: ['Offspring/parents/dam'],
        filterArray: [
            Filter.create('Offspring', infantId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const damId: string = res.rows[0]['Offspring/parents/dam'];

        if(animalsInCage.find(id => id === damId)){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching mother status', e);
        return false;
    }
}

/*
    This function determines if the father is in the destination animal list
 */
export const checkIsFatherInDest = async (infantId: string, animalsInCage: string[]): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'demographicsOffspring',
        columns: ['Offspring/parents/sire'],
        filterArray: [
            Filter.create('Offspring', infantId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const sireId: string = res.rows[0]['Offspring/parents/sire'];

        if(animalsInCage.find(id => id === sireId)){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching father status', e);
        return false;
    }
}

/*
    This function determines if the adopted mother is in the destination animal list
 */
export const checkIsAdoptedMotherInDest = async (infantId: string, animalsInCage: string[]): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'adoptionsOngoing',
        filterArray: [
            Filter.create('Id', infantId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);;
        const damId: string = res.rows[0]['dam'];

        if(animalsInCage.find(id => id === damId)){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching adopted mother status', e);
        return false;
    }
}

/*
    This function determines if the adopted father is in the destination animal list
 */
export const checkIsAdoptedFatherInDest = async (infantId: string, animalsInCage: string[]): Promise<boolean> => {
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'adoptionsOngoing',
        filterArray: [
            Filter.create('Id', infantId, Filter.Types.EQUALS)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);;
        const sireId: string = res.rows[0]['sire'];

        if(animalsInCage.find(id => id === sireId)){
            return true;
        }
        return false;
    } catch (e) {
        console.error('Error fetching adopted mother status', e);
        return false;
    }
}

export const createHousingTransferDataFromHousingRecord = (
    row: any,
    currentLocations?: Record<string, { room: Option<string>, cage: Option<string> }>
): HousingTransferData => {
    const conditions: ConditionCode[] = [];

    const specialCond = row['cond/special_condition'] || row['condNew/special_condition'];
    const specialTitle = row['cond/special_condition/title'] || row['condNew/special_condition/title'];
    const specialCat = row['cond/special_condition/category'] || row['condNew/special_condition/category'];
    if (specialCond) {
        conditions.push({
            value: specialCond,
            label: specialTitle,
            type: specialCat
        });
    }

    const pairCond = row['cond/pair_condition'] || row['condNew/pair_condition'];
    const pairTitle = row['cond/pair_condition/title'] || row['condNew/pair_condition/title'];
    const pairCat = row['cond/pair_condition/category'] || row['condNew/pair_condition/category'];
    if (pairCond) {
        conditions.push({
            value: pairCond,
            label: pairTitle || pairCond,
            type: pairCat
        });
    }

    const cageCond = row['cond/cage_condition'] || row['condNew/cage_condition'];
    const cageTitle = row['cond/cage_condition/title'] || row['condNew/cage_condition/title'];
    const cageCat = row['cond/cage_condition/category'] || row['condNew/cage_condition/category'];
    if (cageCond) {
        conditions.push({
            value: cageCond,
            label: cageTitle || cageCond,
            type: cageCat
        });
    }

    const socialCond = row['cond/social_condition'] || row['condNew/social_condition'];
    const socialTitle = row['cond/social_condition/title'] || row['condNew/social_condition/title'];
    const socialCat = row['cond/social_condition/category'] || row['condNew/social_condition/category'];
    if (socialCond) {
        conditions.push({
            value: socialCond,
            label: socialTitle || socialCond,
            type: socialCat
        });
    }

    const isSpecial = specialCond === 'x' || row.cage === 'Special Housing' || row['cage/cage_number'] === 'Special Housing';
    const inTransit = specialCond === 'it' || row.cage === 'In Transit' || row['cage/cage_number'] === 'In Transit';
    const cageVal = row.cage ?? row.cageNew;
    const cageLabel = row['cage/cage_number'] ?? row['cageNew/cage_number'];

    const destCageOption = isSpecial
        ? { value: 'Special Housing', label: 'Special Housing' }
        : inTransit
        ? { value: 'In Transit', label: 'In Transit' }
        : { value: cageVal ? cageVal.toString() : '', label: cageLabel ? cageLabel.toString() : '' };

    const reasonForMove = row.reason
        ? row.reason.split(',').map((item: string) => ({ value: item.trim(), label: item.trim() }))
        : [];

    const animalId = row.Id || row.id;
    const curLoc = currentLocations ? currentLocations[animalId] : null;

    return {
        id: animalId,
        inDate: row.date ? dayjs(row.date) : dayjs(),
        outDate: row.enddate ? dayjs(row.enddate) : null,
        destinationRoom: { value: row['room/rowid'] || row.room, label: row.room },
        destinationCage: destCageOption,
        condition: conditions,
        reasonForMove: reasonForMove,
        project: row.project !== null && row.project !== undefined ? row.project.toString() : null,
        ejacConfirmed: !!row.ejacConfirmed,
        remarks: row.remark || '',
        performedBy: row.performedby || '',
        alert: false,
        currentRoom: curLoc?.room || { value: row.room, label: row.room },
        currentCage: curLoc?.cage || { value: destCageOption.value, label: destCageOption.label },
        taskId: row.taskid || row.taskId,
        lsid: row.lsid
    };
};

export const createHousingFormFromTaskId = async (taskId: string): Promise<Record<string, HousingTransferData[]>> => {
    const rows = await fetchHousingByTaskId(taskId);
    if (!rows || rows.length === 0) {
        return {};
    }

    const animalIds = rows.map(r => r.Id || r.id).filter(Boolean);
    const currentLocations: Record<string, { room: Option<string>, cage: Option<string> }> = {};

    if (animalIds.length > 0) {
        try {
            const config: Query.SelectRowsOptions = {
                schemaName: 'study',
                queryName: 'demographicsCurLocationNew',
                columns: ['id', 'room', 'room/rowid', 'cage', 'cage/cage_number'],
                filterArray: [Filter.create('id', animalIds, Filter.Types.IN)]
            };
            const result = await labkeyActionSelectWithPromise(config);
            if (result?.rows) {
                result.rows.forEach(r => {
                    const id = r.id || r.Id;
                    const cageLabel = r['cage/cage_number'] || (typeof r.cage === 'object' ? r.cage?.displayValue : r.cage) || '';
                    const cageValue = (typeof r.cage === 'object' ? r.cage?.value : r.cage) || '';
                    currentLocations[id] = {
                        room: { label: r.room || 'Unassigned', value: r.room || 'Unassigned' },
                        cage: { label: cageLabel?.toString() || '', value: cageValue?.toString() || '' }
                    };
                });
            }
        } catch (e) {
            console.error('Error fetching current locations for taskId animals:', e);
        }
    }

    const result: Record<string, HousingTransferData[]> = {};

    for (const row of rows) {
        const data = createHousingTransferDataFromHousingRecord(row, currentLocations);
        const roomKey = row.room || 'Unassigned';
        if (!result[roomKey]) {
            result[roomKey] = [];
        }
        result[roomKey].push(data);
    }

    return result;
};

export const createPrevHousingForm = async (prevFormId: string): Promise<Record<string, HousingTransferData[]>> => {
    const prevForm = await fetchHousingForm(prevFormId);
    if (!prevForm) {
        return {};
    }
    const data = createHousingTransferDataFromHousingRecord(prevForm);
    const roomKey = prevForm.room || 'Unassigned';
    return { [roomKey]: [data] };
};

export const getEffectiveCageId = (animal: HousingTransferData): string | null => {
    if (!animal) return null;
    if (animal.destinationCage?.label === 'Special Housing' || 
        animal.destinationCage?.value === 'Special Housing' || 
        animal.destinationRoom?.label === 'Special Housing' || 
        animal.destinationRoom?.value === 'Special Housing' ||
        (animal.condition && animal.condition.some(c => c.value === 'x')) ||
        animal.destinationCage?.label === 'In Transit' || 
        animal.destinationCage?.value === 'In Transit' || 
        animal.destinationRoom?.label === 'In Transit' || 
        animal.destinationRoom?.value === 'In Transit' ||
        (animal.condition && animal.condition.some(c => c.value === 'it')) ||
        animal.destinationCage?.value === '-1') {
        return null;
    }
    if (animal.destinationRoom?.label === 'No Change' || animal.destinationRoom?.value === 'No Change' ||
        animal.destinationCage?.label === 'No Change' || animal.destinationCage?.value === '0') {
        return animal.currentCage?.value || null;
    }
    return animal.destinationCage?.value || null;
};

export const getEffectiveRoomName = (animal: HousingTransferData, defaultRoom?: string): string => {
    if (!animal) return defaultRoom || 'Unassigned';
    if (animal.destinationRoom?.label === 'No Change' || animal.destinationRoom?.value === 'No Change' ||
        animal.destinationCage?.label === 'No Change' || animal.destinationCage?.value === '0') {
        return animal.currentRoom?.label || defaultRoom || 'Unassigned';
    }
    return animal.destinationRoom?.label || defaultRoom || 'Unassigned';
};

export const getEffectiveCageLabel = (animal: HousingTransferData): string => {
    if (!animal) return '';
    if (animal.destinationRoom?.label === 'No Change' || animal.destinationRoom?.value === 'No Change' ||
        animal.destinationCage?.label === 'No Change' || animal.destinationCage?.value === '0') {
        return animal.currentCage?.label || animal.currentCage?.value || 'No Change';
    }
    return animal.destinationCage?.label || animal.destinationCage?.value || '';
};

export const getOriginalCageId = (animal: HousingTransferData): string | null => {
    return animal?.currentCage?.value || null;
};

export const computePlannedOccupantsFromPhysical = (
    cageId: string,
    physicalAnimalIds: string[],
    allAnimals: HousingTransferData[],
    candidateAnimalId?: string
): string[] => {
    let occupants = [...physicalAnimalIds];

    // Remove any moving away from this cage
    const leavingIds = new Set(
        allAnimals
            .filter(a => {
                const orig = getOriginalCageId(a);
                const dest = getEffectiveCageId(a);
                return orig === cageId && dest !== cageId;
            })
            .map(a => a.id)
    );
    occupants = occupants.filter(id => !leavingIds.has(id));

    // Add any moving into this cage
    allAnimals.forEach(a => {
        const orig = getOriginalCageId(a);
        const dest = getEffectiveCageId(a);
        if (dest === cageId && orig !== cageId && !occupants.includes(a.id)) {
            occupants.push(a.id);
        }
    });

    // Ensure candidate animal is included if specified
    if (candidateAnimalId && !occupants.includes(candidateAnimalId)) {
        occupants.push(candidateAnimalId);
    }

    return occupants;
};

export const getPlannedOccupantsForCage = async (
    cageId: string,
    allAnimals: HousingTransferData[],
    candidateAnimalId?: string
): Promise<string[]> => {
    const physicalAnimals = await findAnimalsInCage(cageId);
    return computePlannedOccupantsFromPhysical(
        cageId,
        physicalAnimals.map(a => a.id),
        allAnimals,
        candidateAnimalId
    );
};


// In-memory cache to avoid redundant queries during the session
const projectAssignmentCache = new Map<string, boolean>();

export const isMatchingProject = (projectVal: any, targetProject: string = EXEMPT_PROJECT_ID): boolean => {
    if (projectVal === null || projectVal === undefined) {
        return false;
    }
    let str: string = '';
    if (typeof projectVal === 'object') {
        if (projectVal.value !== undefined && projectVal.value !== null) {
            str = projectVal.value.toString().trim();
        } else if (projectVal.project !== undefined && projectVal.project !== null) {
            str = projectVal.project.toString().trim();
        } else {
            str = projectVal.toString().trim();
        }
    } else {
        str = projectVal.toString().trim();
    }
    if (!str) {
        return false;
    }
    return str === targetProject || parseInt(str, 10) === parseInt(targetProject, 10);
};

/**
 * Checks if any of the given animals (HousingTransferData or animal ID string)
 * belongs to the target project (defaults to '20031102').
 * Checks:
 * 1. animal.project if an animal object is provided
 * 2. In-memory cache for the animal ID
 * 3. Batch query against study.ActiveAssignments
 */
export const checkAnyAnimalBelongsToProject = async (
    animals: (HousingTransferData | string)[],
    targetProject: string = EXEMPT_PROJECT_ID
): Promise<boolean> => {
    if (!animals || animals.length === 0) return false;

    const uncachedIds: string[] = [];

    for (const a of animals) {
        if (!a) continue;
        const animalId = typeof a === 'string' ? a.trim() : a.id?.trim();
        if (!animalId) continue;

        // 1. If animal object has project property matching targetProject
        if (typeof a === 'object' && isMatchingProject(a.project, targetProject)) {
            return true;
        }

        // 2. Check cache
        const cacheKey = `${animalId.toLowerCase()}_${targetProject}`;
        if (projectAssignmentCache.has(cacheKey)) {
            if (projectAssignmentCache.get(cacheKey)) {
                return true;
            }
        } else if (!uncachedIds.some(id => id.toLowerCase() === animalId.toLowerCase())) {
            uncachedIds.push(animalId);
        }
    }

    if (uncachedIds.length === 0) {
        return false;
    }

    // 3. Batch query ActiveAssignments for uncached animal IDs
    const config: Query.SelectRowsOptions = {
        schemaName: 'study',
        queryName: 'ActiveAssignments',
        columns: ['Id', 'project'],
        filterArray: [
            Filter.create('Id', uncachedIds, Filter.Types.IN)
        ]
    };

    try {
        const res = await labkeyActionSelectWithPromise(config);
        const matchingAnimalIds = new Set<string>();

        if (res?.rows) {
            res.rows.forEach(row => {
                const rowId = (row.Id || row.id)?.toString().trim();
                if (rowId && isMatchingProject(row.project, targetProject)) {
                    matchingAnimalIds.add(rowId.toLowerCase());
                }
            });
        }

        for (const id of uncachedIds) {
            const isMatch = matchingAnimalIds.has(id.toLowerCase());
            projectAssignmentCache.set(`${id.toLowerCase()}_${targetProject}`, isMatch);
        }

        return matchingAnimalIds.size > 0;
    } catch (e) {
        console.error('Error checking active assignments for project exemption:', e);
        return false;
    }
};

export const checkAnimalBelongsToProject = async (
    animal: HousingTransferData | string,
    targetProject: string = EXEMPT_PROJECT_ID
): Promise<boolean> => {
    return checkAnyAnimalBelongsToProject([animal], targetProject);
};