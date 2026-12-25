//! 不依賴 Windows 的核心邏輯（可在任何平台跑測試）。
pub mod gacha;
pub mod i18n;
pub mod link;
pub mod queue;
pub mod session;

#[cfg(test)]
mod tests;
