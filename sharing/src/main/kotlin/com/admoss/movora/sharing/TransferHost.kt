package com.admoss.movora.sharing

/** Implemented by the Application so the foreground service can reach the app-wide coordinator. */
interface TransferHost {
    val coordinator: TransferCoordinator
}
