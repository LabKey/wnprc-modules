/*
 * Copyright (c) 2020-2026 Board of Regents of the University of Wisconsin System
 *
 * Licensed under the Apache License, Version 2.0: http://www.apache.org/licenses/LICENSE-2.0
 */
var console = require("console");
var WNPRC = require("wnprc_ehr/WNPRC").WNPRC;

function afterInsert (row, errors){
    WNPRC.Utils.getJavaHelper().sendProjectNotification(row.key);
}

function beforeUpdate(row, oldRow, errors){
    WNPRC.Utils.getJavaHelper().sendProjectNotification(row.key);
}
