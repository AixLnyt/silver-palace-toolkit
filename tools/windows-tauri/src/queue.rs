//! 兩階段佇列：換 token 立即平行執行，翻頁依複製順序一次一個。
use std::sync::mpsc::{channel, Sender};
use std::thread::{self, JoinHandle};

type Job = Box<dyn FnOnce() + Send>;

pub struct Queue {
    tx: Sender<Job>,
}

impl Queue {
    pub fn new() -> Self {
        let (tx, rx) = channel::<Job>();
        thread::spawn(move || {
            for job in rx {
                job();
            }
        });
        Self { tx }
    }

    pub fn push<T: Send + 'static>(
        &self,
        first: impl FnOnce() -> Result<T, String> + Send + 'static,
        second: impl FnOnce(Result<T, String>) + Send + 'static,
    ) {
        let handle: JoinHandle<Result<T, String>> = thread::spawn(first);
        let _ = self.tx.send(Box::new(move || {
            second(handle.join().unwrap_or_else(|_| Err("internal error".into())))
        }));
    }
}
