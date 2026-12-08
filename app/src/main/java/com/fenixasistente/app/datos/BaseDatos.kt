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

/** Una nota («anota que…»). `creada` en milisegundos desde 1970. */
@Entity(tableName = "notas")
data class Nota(@PrimaryKey(autoGenerate = true) val id: Long = 0, val texto: String, val creada: Long)

/** Un dato que el usuario pidió recordar («recuerda que…»). */
@Entity(tableName = "datos")
data class Dato(@PrimaryKey(autoGenerate = true) val id: Long = 0, val texto: String, val creado: Long)

/** Un recordatorio. `cuando` en milisegundos desde 1970. */
@Entity(tableName = "recordatorios")
data class Recordatorio(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mensaje: String,
    val cuando: Long,
    val hecho: Boolean = false,
)

@Dao
interface NotaDao {
    @Insert suspend fun insertar(n: Nota): Long
    /** Más reciente primero. */
    @Query("SELECT * FROM notas ORDER BY creada DESC, id DESC") suspend fun todos(): List<Nota>
    @Query("DELETE FROM notas WHERE id = :id") suspend fun borrar(id: Long)
}

@Dao
interface DatoDao {
    @Insert suspend fun insertar(d: Dato): Long
    @Query("SELECT * FROM datos ORDER BY creado DESC, id DESC") suspend fun todos(): List<Dato>
    @Query("DELETE FROM datos WHERE id = :id") suspend fun borrar(id: Long)
}

@Dao
interface RecordatorioDao {
    @Insert suspend fun insertar(r: Recordatorio): Long
    @Query("SELECT * FROM recordatorios ORDER BY cuando DESC, id DESC") suspend fun todos(): List<Recordatorio>
    @Query("DELETE FROM recordatorios WHERE id = :id") suspend fun borrar(id: Long)
    /** Los que aún no han sonado, el más próximo primero. */
    @Query("SELECT * FROM recordatorios WHERE hecho = 0 ORDER BY cuando ASC") suspend fun pendientes(): List<Recordatorio>
    @Query("UPDATE recordatorios SET hecho = 1 WHERE id = :id") suspend fun marcarHecho(id: Long)
}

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
