package org.stypox.dicio.cards

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton

/** Builds a fresh [UtteranceProcessor] from the current local cards/triggers on every utterance. */
@Singleton
class CardsEngine @Inject constructor(private val repository: CardsRepository) {
    fun processor(): UtteranceProcessor =
        UtteranceProcessor(repository.cards.value, repository.triggers.value)

    fun repository(): CardsRepository = repository
}

@Module
@InstallIn(SingletonComponent::class)
object CardsModule {
    @Provides
    @Singleton
    fun provideCardsEngine(repository: CardsRepository): CardsEngine = CardsEngine(repository)
}
