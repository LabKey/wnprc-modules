/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */
select
h.id,
h.room,
h.cageNew,
h.condNew,
h.id.numRoommates.numRoommates as numRoommates,
CASE
  WHEN (h.condNew.final_condition = 's' or h.condNew.final_condition LIKE '%pc%') AND h.id.numRoommates.numRoommates != 0 THEN 'ERROR'
  WHEN (h.condNew.final_condition LIKE 'p%') AND h.id.numRoommates.numRoommates != 1 THEN 'ERROR'
  WHEN (h.condNew.final_condition LIKE 'g%') AND h.id.numRoommates.numRoommates < 2 THEN 'ERROR'
  ELSE null
END as conditionStatus

from study.housing h

where h.enddate is null

