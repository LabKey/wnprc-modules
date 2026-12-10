/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */

SELECT
  c.location,
  c.room,
  c.cage,

  c.TotalAnimalsOver5Months,
  c.animals,
  c.Availabilities,
  c.TotalAnimals5Months,
  c.Animals5Mo,
  c.marmCount,

  c.HeaviestWeight,
  c.weights,
  c.ReqSqFts,
  round(c.sqft, 1) as CageSqft,
  round(c.ReqSqFt, 1) as ReqSqFt,

  c.height as CageHeight,
  c.ReqHeight,


  CASE
    WHEN c.sqft <  c.ReqSqft THEN 'Too Small'
--     WHEN c.marmCount > 0 AND c.sqft < c.marmCount THEN 'Too Small For Marms'
    ELSE null
  END as sizeStatus,

  CASE WHEN c.height < c.ReqHeight
    THEN 'Too Short'
    ELSE null
  END as heightStatus,

  CASE
    WHEN (c.height < c.ReqHeight OR c.sqft <  c.ReqSqft) THEN 'ERROR'
--     WHEN c.marmCount > 0 AND (c.height < c.ReqHeight OR c.sqft < c.marmCount) THEN 'ERROR'
    ELSE 'OK'
  END as cageStatus

FROM (

SELECT
  c.location as location,
  r.room,
  c.cage_number as cage,
  c.height as height,
  c.sqft as sqft,
  h.ReqHeight,
  --NOTE: marms always get 1 sq ft per animal
  cast(case
    when h.marmCount > 1 then h.marmCount
    else h.ReqSqFt
  end as float) ReqSqFt,

  h.marmCount,

  h.TotalAnimalsOver5Months,
  h3.TotalAnimals5Months,
  h.Animals,
  h.Availabilities,
  h3.Animals5Mo,
  h.HeaviestWeight,
  h.weights,
  h.ReqSqFts

FROM cageui.cages c
JOIN cageui.racks r
  ON (c.rack = r.objectid)

LEFT JOIN (
  SELECT
    h.cageNew,
    count(DISTINCT h.id) as TotalAnimalsOver5Months,
    sum(
      CASE
        WHEN (h.id.dataset.demographics.species = 'Marmoset') THEN 1
        ELSE 0
      END
    ) as marmCount,
    group_concat(h.id) as Animals,
    group_concat(h.id.activeAssignments.Availability) as Availabilities,
    sum(c1.sqft) as ReqSqFt,
    group_concat(c1.sqft) as ReqSqFts,
    max(c1.height) as ReqHeight,
    max(h.Id.mostRecentWeight.mostRecentWeight) as HeaviestWeight,
    group_concat(CAST(truncate(round(CAST(h.Id.mostRecentWeight.mostRecentWeight AS numeric),2),2) as VARCHAR)) as Weights
    FROM study.housing h
    LEFT JOIN ehr_lookups.cageclass c1
    ON (c1.low <= h.Id.mostRecentWeight.mostRecentWeight AND h.Id.mostRecentWeight.mostRecentWeight < c1.high)
    WHERE h.enddate IS NULL
    AND h.id.age.ageInMonths >= 5.0
    GROUP BY h.cageNew
  ) h
  ON (c.objectid=h.cageNew)

--join 5 month old animals
LEFT JOIN (
  SELECT
    h.cageNew,
    count(DISTINCT h.id) as TotalAnimals5Months,
    group_concat(h.id) as Animals5Mo
    FROM study.housing h
    WHERE h.enddate IS NULL
    AND h.id.age.ageInMonths = 5.0
    GROUP BY h.cageNew
  ) h3
  ON (c.objectid=h3.cageNew)

WHERE h.TotalAnimalsOver5Months is not null

) c

WHERE (c.height < c.ReqHeight OR c.sqft < c.ReqSqFt)

