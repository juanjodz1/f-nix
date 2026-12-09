package com.fenixasistente.app.herramientas

import com.fenixasistente.app.datos.Dato
import com.fenixasistente.app.datos.DatoDao
import com.fenixasistente.app.datos.Nota
import com.fenixasistente.app.datos.NotaDao

/** DAOs en memoria para probar las herramientas sin base de datos. */
class NotaDaoFalso : NotaDao {
    val notas = mutableListOf<Nota>()
    override suspend fun insertar(n: Nota): Long { val id = notas.size + 1L; notas += n.copy(id = id); return id }
    override suspend fun todos() = notas.sortedWith(compareByDescending<Nota> { it.creada }.thenByDescending { it.id })
    override suspend fun borrar(id: Long) { notas.removeAll { it.id == id } }
}

class DatoDaoFalso : DatoDao {
    val datos = mutableListOf<Dato>()
    override suspend fun insertar(d: Dato): Long { val id = datos.size + 1L; datos += d.copy(id = id); return id }
    override suspend fun todos() = datos.sortedWith(compareByDescending<Dato> { it.creado }.thenByDescending { it.id })
    override suspend fun borrar(id: Long) { datos.removeAll { it.id == id } }
}
