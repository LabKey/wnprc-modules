/*
 * Copyright (c) 2016-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */

--this query displays all animals co-housed with each housing record
--to be considered co-housed, they only need to overlap by any period of time
--
-- Performance note:
-- Instead of an O(N^2) self-join with OR predicates on (cage, overlap), we map each
-- housing interval to its canonical dyadic (power-of-2 day) segment tree nodes and
-- each housing start day to its O(log D) ancestor nodes, turning interval overlap
-- matching into an equality hash join in O((N + output) log D) time.
WITH
    lvl AS (
        SELECT v.column1 AS k, v.column2 AS p2
        FROM (VALUES
                  (0, 1), (1, 2), (2, 4), (3, 8), (4, 16), (5, 32),
                  (6, 64), (7, 128), (8, 256), (9, 512), (10, 1024), (11, 2048),
                  (12, 4096), (13, 8192), (14, 16384), (15, 32768), (16, 65536), (17, 131072)
             ) AS v
    ),
    h AS (
        SELECT
            h_raw.lsid,
            h_raw.id,
            h_raw.date,
            h_raw.enddate,
            h_raw.end_coalesced,
            h_raw.room,
            h_raw.cage,
            COALESCE(h_raw.cage, '') AS cage_key,
            CASE WHEN h_raw.cage IS NULL THEN 1 ELSE 0 END AS cage_is_null,
            h_raw.duration,
            h_raw.reason,
            h_raw.qcstate,
            -- Clamp day offsets to [0, 2^17 - 1] (1900-01-01 through 2258-11-05);
            -- clamping is monotone, so overlapping intervals always remain overlapping.
            CASE WHEN h_raw.raw_d0 < 0 THEN 0 WHEN h_raw.raw_d0 > 131071 THEN 131071 ELSE h_raw.raw_d0 END AS d0,
            CASE WHEN h_raw.raw_d1 < 0 THEN 0 WHEN h_raw.raw_d1 > 131071 THEN 131071 ELSE h_raw.raw_d1 END AS d1
        FROM (
                 SELECT
                     h0.lsid,
                     h0.id,
                     h0.date,
                     h0.enddate,
                     h0.enddateTimeCoalesced AS end_coalesced,
                     h0.room,
                     COALESCE(h0.cageNew, h0.cage) as cage,
                     h0.duration,
                     IFDEFINED(h0.reason) AS reason,
                     h0.qcstate,
                     age_in_days(CAST('1900-01-01' AS DATE), h0.date) AS raw_d0,
                     age_in_days(CAST('1900-01-01' AS DATE), h0.enddateTimeCoalesced) AS raw_d1
                 FROM study.Housing h0
                 WHERE h0.qcstate.publicdata = true
             ) h_raw
    ),
-- Canonical dyadic segment tree decomposition of each valid interval [d0, d1]
    h_nodes AS (
        SELECT
            b.lsid,
            b.id,
            b.date,
            b.enddate,
            b.end_coalesced,
            b.room,
            b.cage_key,
            b.cage_is_null,
            b.k,
            CASE WHEN side.column1 = 0 THEN b.mL ELSE b.mR END AS m
        FROM (
                 SELECT
                     h.lsid,
                     h.id,
                     h.date,
                     h.enddate,
                     h.end_coalesced,
                     h.room,
                     h.cage_key,
                     h.cage_is_null,
                     lvl.k,
                     (h.d0 + lvl.p2 - 1) / lvl.p2 AS mL,
                     (h.d1 + 1) / lvl.p2 - 1 AS mR
                 FROM h
                          CROSS JOIN lvl
                 WHERE h.room IS NOT NULL
                   AND h.date IS NOT NULL
                   AND h.date < h.end_coalesced
                   AND h.d0 <= h.d1
                   AND (h.d1 - h.d0 + 1) >= lvl.p2
             ) b
                 CROSS JOIN (VALUES (0), (1)) AS side
        WHERE b.mL <= b.mR
          AND (
            (side.column1 = 0 AND (b.mL % 2) = 1)
                OR
            (side.column1 = 1 AND (b.mR % 2) = 0)
            )
    ),
-- Ancestor dyadic nodes containing each housing record's start day d0
    h_ancestors AS (
        SELECT
            h.lsid,
            h.id,
            h.date,
            h.enddate,
            h.end_coalesced,
            h.room,
            h.cage_key,
            h.cage_is_null,
            lvl.k,
            h.d0 / lvl.p2 AS m
        FROM h
                 CROSS JOIN lvl
        WHERE h.room IS NOT NULL
          AND h.date IS NOT NULL
    ),
-- Match each overlapping pair once in (date, lsid) order: e = earlier, l = later
    pair_matches AS (
        SELECT
            e.lsid AS e_lsid,
            e.id AS e_id,
            e.date AS e_date,
            e.enddate AS e_enddate,
            e.end_coalesced AS e_end_coalesced,
            l.lsid AS l_lsid,
            l.id AS l_id,
            l.date AS l_date,
            l.enddate AS l_enddate,
            l.end_coalesced AS l_end_coalesced
        FROM h_nodes e
                 INNER JOIN h_ancestors l
                            ON e.room = l.room
                                AND e.cage_key = l.cage_key
                                AND e.cage_is_null = l.cage_is_null
                                AND e.k = l.k
                                AND e.m = l.m
        WHERE e.id != l.id
          AND (e.date < l.date OR (e.date = l.date AND e.lsid < l.lsid))
          AND l.date < e.end_coalesced
          AND l.end_coalesced > e.date
    ),
    directed_pairs AS (
        SELECT
            CASE WHEN dir.column1 = 0 THEN pm.e_lsid ELSE pm.l_lsid END AS h1_lsid,
            CASE WHEN dir.column1 = 0 THEN pm.l_lsid ELSE pm.e_lsid END AS h2_lsid,
            CASE WHEN dir.column1 = 0 THEN pm.l_id ELSE pm.e_id END AS h2_id,
            CASE WHEN dir.column1 = 0 THEN pm.l_date ELSE pm.e_date END AS h2_date,
            CASE WHEN dir.column1 = 0 THEN pm.l_enddate ELSE pm.e_enddate END AS h2_enddate,
            CASE WHEN dir.column1 = 0 THEN pm.l_end_coalesced ELSE pm.e_end_coalesced END AS h2_end_coalesced
        FROM pair_matches pm
                 CROSS JOIN (VALUES (0), (1)) AS dir
    )
SELECT
    t.lsid,
    t.id,
    t.date as StartDate,
    t.enddate as RemovalDate,
    t.room,
    t.cage,
    t.RoommateId,
    t.RoommateStart,
    t.RoommateEnd,
    t.reason,
    TIMESTAMPDIFF('SQL_TSI_DAY', t.RoommateStart, COALESCE(t.RoommateEnd, now())) as DaysCoHoused,
    t.duration,
    t.qcstate

FROM (

         SELECT

             h1.lsid,
             h1.id,
             h1.date,
             h1.enddate,
             h1.room,
             h1.cage,
             p.h2_id as RoommateId,
             CASE
                 WHEN p.h2_lsid IS NOT NULL AND p.h2_date > h1.date THEN p.h2_date
                 else h1.date
                 END AS RoommateStart,
             CASE
                 WHEN p.h2_lsid IS NOT NULL AND p.h2_end_coalesced < h1.end_coalesced THEN p.h2_enddate
                 else h1.enddate
                 END AS RoommateEnd,
             h1.duration,
             h1.reason,
             h1.qcstate
         FROM h h1

                  LEFT JOIN directed_pairs p
                            ON p.h1_lsid = h1.lsid

     ) t