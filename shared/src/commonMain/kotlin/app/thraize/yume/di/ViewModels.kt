package app.thraize.yume.di

import app.thraize.yume.core.nav.BrowseSpec
import app.thraize.yume.feature.browse.BrowseViewModel
import app.thraize.yume.feature.detail.DetailViewModel
import app.thraize.yume.feature.explore.ExploreViewModel
import app.thraize.yume.feature.home.HomeViewModel
import app.thraize.yume.feature.schedule.ScheduleViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf

internal fun Module.registerViewModels() {
    viewModelOf(::HomeViewModel)
    viewModelOf(::ExploreViewModel)
    viewModelOf(::ScheduleViewModel)
    viewModel { params -> BrowseViewModel(params.get<BrowseSpec>(), get()) }
    viewModel { params -> DetailViewModel(params.get<Int>(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}
