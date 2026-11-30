package com.edusistem.core.shared.domain.outputports;

import java.io.IOException;

public interface FileStoragePort {

    /**
     * Guarda el contenido bajo el directorio lógico indicado y devuelve la ruta relativa almacenada. Si se llama dentro
     * de una transacción y esta se revierte, el archivo se borra (nada en la base de datos lo referencia).
     */
    String store(String directory, String fileName, byte[] content);

    byte[] read(String relativePath) throws IOException;

    boolean exists(String relativePath);

    /** Borra el archivo si existe. */
    void delete(String relativePath) throws IOException;

    /**
     * Borra el archivo cuando la transacción en curso se confirme (o ya, si no hay ninguna). Si se revierte, el archivo
     * se conserva porque la base de datos lo sigue referenciando. Los fallos al borrar solo se registran.
     */
    void deleteAfterCommit(String relativePath);
}
