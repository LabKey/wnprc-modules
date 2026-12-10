/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 *
 */

/*
 * This query looks at the intervals that an animal was housed in a certain location and grabs
 * all of the cage observations for that time associates them with the animal Id.
 *
 *        ** NOTE: WITHOUT A FILTER, THIS QUERY COULD TAKE A WHILE TO RUN **
 */
SELECT
    housing.Id,
    housing.date AS inDate,
    housing.endDate AS outDate,
    housing.room.area AS area,
    co.*,
    'cage' AS obsType
FROM study.housing AS housing
         JOIN ehr.cage_observations AS co
              ON co.room = housing.room
                  AND co.cage = housing.cage
                  AND (
                     (housing.endDate IS NULL OR housing.endDate >= co.date)
                         AND housing.date <= co.date
                     )

UNION ALL

-- All housing periods with matching cageNew observations
SELECT
    housing.Id,
    housing.date AS inDate,
    housing.endDate AS outDate,
    housing.room.area AS area,
    co.*,
    'cageNew' AS obsType
FROM study.housing AS housing
         JOIN ehr.cage_observations AS co
              ON co.room = housing.room
                  AND co.cageNew = housing.cageNew
                  AND (
                     (housing.endDate IS NULL OR housing.endDate >= co.date)
                         AND housing.date <= co.date
                     )