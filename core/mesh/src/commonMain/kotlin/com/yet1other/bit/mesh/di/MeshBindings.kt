package com.yet1other.bit.mesh.di

import com.yet1other.bit.mesh.MeshRouterFactory
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Binds
import dev.zacsweers.metro.ContributesTo

@ContributesTo(AppScope::class)
@BindingContainer
abstract class MeshBindings {
    @Binds internal abstract val DefaultMeshRouterFactory.bindMeshRouterFactory: MeshRouterFactory
}
