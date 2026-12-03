package com.example.gym360.data.local.entity;

import androidx.annotation.NonNull;
import androidx.room.Entity;

@Entity(tableName = "exercises", primaryKeys = { "scope", "id" })
public class ExerciseEntity {
    @NonNull
    public String scope = "", id = "", payload = "", syncState = "SYNCED", revision = "", error = "";
    public boolean notifyOnSync;
    public long changedAtMillis, remoteAtMillis;
}
