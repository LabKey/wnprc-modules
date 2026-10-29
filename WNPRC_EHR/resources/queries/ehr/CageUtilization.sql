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

SELECT
    c.room || '-' || c.cage_number as location,
    c.room,
    c.cage_number,
    c.cage_object_id,
    count(DISTINCT h.id) as TotalAnimals,
    group_concat(DISTINCT h.id, chr(10)) as animals

FROM cageui.cagesInRoom c

         LEFT JOIN study.housing h

                   ON (c.room=h.room AND c.cage_object_id=h.cage)

WHERE h.isActive = true

GROUP BY c.room, c.cage_number, c.cage_object_id;

