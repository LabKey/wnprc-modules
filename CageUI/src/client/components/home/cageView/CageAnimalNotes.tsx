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
import * as React from 'react';
import { FC } from 'react';
import '../../../cageui.scss';
import { Cage } from '../../../types/typings';

interface CageAnimalNotesProps {
    cage: Cage;
}

export const CageAnimalNotes: FC<CageAnimalNotesProps> = (props) => {
    const { cage } = props;
    const animals = cage?.animals ?? [];

    if (animals.length === 0) {
        return (
            <div className="cage-animal-notes-container">
                <div className="cage-animal-notes-empty">
                    No animals currently in this cage.
                </div>
            </div>
        );
    }

    return (
        <div className="cage-animal-notes-container">
            <div className="cage-animal-notes-grid">
                {animals.map((animal, index) => {
                    const hasRemark = Boolean(animal.remark && animal.remark.trim().length > 0);
                    return (
                        <article
                            className="cage-animal-note-card"
                            key={`${animal.id}-${index}`}
                        >
                            <header className="cage-animal-note-card-header">
                                <h3 className="cage-animal-note-card-title">{animal.id}</h3>
                            </header>
                            <div className="cage-animal-note-card-body">
                                {hasRemark ? (
                                    <p className="cage-animal-note-text">{animal.remark}</p>
                                ) : (
                                    <p className="cage-animal-note-empty-text">No remark.</p>
                                )}
                            </div>
                        </article>
                    );
                })}
            </div>
        </div>
    );
};
