use eskerra_vault_search::{open_search_index, rebuild_index_at, run_indexed_search};
use serde_json::{json, Value};
use std::ffi::{c_char, CStr, CString};
use std::path::Path;
use std::sync::Mutex;

type Search = Box<dyn Fn(&str) -> Result<Value, String> + Send>;
static SEARCH: Mutex<Option<Search>> = Mutex::new(None);

fn describe(result: Result<Value, String>) -> *mut c_char {
    let response = result.unwrap_or_else(|error| json!({ "error": error }));
    CString::new(response.to_string()).unwrap().into_raw()
}

fn initialize(root: &str, index_path: &str) -> Result<Value, String> {
    let index_path = Path::new(index_path);
    let outcome = rebuild_index_at(Path::new(root), index_path).map_err(|err| err.to_string())?;
    let (index, reader) = open_search_index(index_path).map_err(|err| err.to_string())?;
    *SEARCH.lock().unwrap() = Some(Box::new(move |query| {
        // Tauri's all-files command maps query errors to an empty list.
        let notes = run_indexed_search(&index, &reader, query, 200).unwrap_or_default();
        serde_json::to_value(notes).map_err(|err| err.to_string())
    }));
    Ok(json!({ "indexed": outcome.indexed_notes, "skipped": outcome.skipped_notes }))
}

#[no_mangle]
pub unsafe extern "C" fn parity_initialize(
    root: *const c_char,
    index_path: *const c_char,
) -> *mut c_char {
    let root = CStr::from_ptr(root).to_str().unwrap();
    let index_path = CStr::from_ptr(index_path).to_str().unwrap();
    describe(initialize(root, index_path))
}

#[no_mangle]
pub unsafe extern "C" fn parity_query(query: *const c_char) -> *mut c_char {
    let query = CStr::from_ptr(query).to_str().unwrap();
    let search = SEARCH.lock().unwrap();
    describe(match search.as_ref() {
        Some(search) => search(query),
        None => Err("Initialize the parity index first".to_owned()),
    })
}

#[no_mangle]
pub extern "C" fn parity_close() {
    *SEARCH.lock().unwrap() = None;
}

#[no_mangle]
pub unsafe extern "C" fn parity_free(response: *mut c_char) {
    drop(CString::from_raw(response));
}
