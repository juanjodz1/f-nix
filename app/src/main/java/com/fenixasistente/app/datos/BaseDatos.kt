package com.fenixasistente.app.datos

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Nota::class, Dato::class, Recordatorio::class], version = 1, exportSchema = false)
abstract class BaseDatos : RoomDatabase() {
    abstract fun notas(): NotaDao
    abstract fun datos(): DatoDao
    abstract fun recordatorios(): RecordatorioDao

    companion object {
        fun abrir(context: Context): BaseDatos =
            Room.databaseBuilder(context, BaseDatos::class.java, "fenix.db").build()
    }
}
