/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */
select
h.id,
h.room,
h.cageNew,
h.cond,
h.id.numRoommates.numRoommates as numRoommates,
CASE
  WHEN (h.cond = 's' or h.cond = 'pc') AND h.id.numRoommates.numRoommates != 0 THEN 'ERROR'
  WHEN (h.cond = 'p' or h.cond = 'm' or h.cond = 'f' or h.cond = 'b') AND h.id.numRoommates.numRoommates != 1 THEN 'ERROR'
  WHEN (h.cond = 'g' or h.cond = 'gam' or h.cond = 'gf' or h.cond = 'gm' or h.cond = 'gmf' ) AND h.id.numRoommates.numRoommates < 2 THEN 'ERROR'
  ELSE null
END as conditionStatus

from study.housing h

where h.enddate is null

