/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */

SELECT

i.id,
i.area,
i.room,
i.cageNew,
i.cage,
i.date,
i.DateOnly,
'Obs' as type,
i.performedby,
i.remark,
i.dataset,
i.description,
i.qcstate

from study.irregularObs i
where i.isIrregular = true

UNION ALL

SELECT

t.id,
t.CurrentArea as area,
t.CurrentRoom as room,
t.CurrentCage as cageNew,
null as Cage,
t.date,
cast(t.date as DATE) as DateOnly,
'Treatment' as type,
t.performedby,
t.remark,
t.dataset,
t.description2,
treatmentStatus as qcstate

FROM treatmentSchedule t


