pub use assahtout_core::i18n::*;
pub use assahtout_core::tf;

pub fn apply_component_locale() {
    gpui_kit::component::set_locale(language().code());
}
