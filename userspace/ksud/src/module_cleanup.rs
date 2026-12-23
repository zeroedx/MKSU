//! Optional cleanup for manual uninstalls. Names suggest candidates, never ownership.
//! Revalidate automatic and explicit selections against the original snapshot.
use crate::{defs, module::validate_module_id};
use anyhow::{Result, ensure};
use std::{
    collections::{BTreeMap, BTreeSet},
    fs,
    io::Write,
    os::unix::fs::MetadataExt,
    path::{Path, PathBuf},
};
use tempfile::NamedTempFile;

const SHARED: &[&str] = &[
    "ksu",
    "ksud",
    "magisk",
    "ap",
    "apd",
    "modules",
    "modules_update",
    "metamodule",
    "lspd",
    "zygisk",
    "zygiskd",
    "root",
    "backup",
    "bin",
    "log",
    "logs",
    "config",
    "tmp",
    "cache",
    "service.d",
    "post-fs-data.d",
    "post-mount.d",
    "boot-completed.d",
    "emulated-soft-reboot.d",
    "initrc.d",
    "modules.img",
    "magisk.db",
];

const STAGES: &[&str] = &[
    "post-fs-data",
    "post-mount",
    "service",
    "boot-completed",
    "emulated-soft-reboot",
    "initrc",
];

fn snapshot(path: &Path, mounts: &str) -> Option<String> {
    let meta = path.symlink_metadata().ok()?;
    if !(meta.is_dir() || meta.is_file()) || path.canonicalize().ok()? != path {
        return None;
    }
    if mounts
        .lines()
        .filter_map(|line| line.split_whitespace().nth(4))
        .any(|mount| Path::new(mount).starts_with(path))
    {
        return None;
    }
    Some(format!(
        "{}:{}:{}:{}:{}",
        path.display(),
        meta.dev(),
        meta.ino(),
        meta.ctime(),
        meta.ctime_nsec()
    ))
}

fn scan(id: &str, adb: &Path, tmp: &Path, mounts: &str) -> Result<BTreeMap<String, PathBuf>> {
    validate_module_id(id)?;
    ensure!(!mounts.is_empty(), "Mount information unavailable");
    let mut found = BTreeMap::new();
    if SHARED.iter().any(|name| id.eq_ignore_ascii_case(name))
        || Path::new(id)
            .extension()
            .is_some_and(|ext| ext.eq_ignore_ascii_case("d"))
    {
        return Ok(found);
    }
    let mut add = |path: PathBuf| {
        if let Some(token) = snapshot(&path, mounts) {
            found.insert(token, path);
        }
    };
    for dir in [adb, tmp] {
        for suffix in ["", ".conf", ".json", ".log", ".prop"] {
            add(dir.join(format!("{id}{suffix}")));
        }
    }
    for &stage in STAGES {
        let ext = if stage == "initrc" { "rc" } else { "sh" };
        let path = adb.join(format!("{stage}.d/{id}.{ext}"));
        if path.is_file() {
            add(path);
        }
    }
    Ok(found)
}

// Never descend into existing app data. Include symlinks in the baseline so
// replacing one during install cannot turn an old path into a new candidate.
fn inventory(adb: &Path, tmp: &Path) -> Result<BTreeSet<PathBuf>> {
    let mut paths = BTreeSet::new();
    let stages = STAGES.iter().map(|stage| adb.join(format!("{stage}.d")));
    for dir in [adb.to_owned(), tmp.to_owned()].into_iter().chain(stages) {
        match fs::symlink_metadata(&dir) {
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => continue,
            Err(e) => return Err(e.into()),
            Ok(meta) => ensure!(
                meta.is_dir() && dir.canonicalize()? == dir,
                "Unexpected scan root"
            ),
        }
        for entry in fs::read_dir(dir)? {
            paths.insert(entry?.path());
            ensure!(paths.len() <= 8192, "Too many entries to track safely");
        }
    }
    Ok(paths)
}

fn eligible(path: &Path, adb: &Path, tmp: &Path) -> bool {
    let Some(name) = path.file_name().and_then(|n| n.to_str()) else {
        return false;
    };
    if name.starts_with('.')
        || name.trim() != name
        || !name
            .chars()
            .all(|c| c.is_alphanumeric() || " ._-".contains(c))
    {
        return false;
    }
    if path.parent() == Some(adb) || path.parent() == Some(tmp) {
        return !SHARED
            .iter()
            .any(|shared| name.eq_ignore_ascii_case(shared))
            && !path
                .extension()
                .is_some_and(|ext| ext.eq_ignore_ascii_case("d"));
    }
    STAGES.iter().any(|stage| {
        let ext = if *stage == "initrc" { "rc" } else { "sh" };
        path.parent() == Some(adb.join(format!("{stage}.d")).as_path())
            && path.extension().is_some_and(|e| e == ext)
            && path.is_file()
    })
}

const TRACK_LIMIT: usize = 128;
const RECORD_LIMIT: u64 = 65536;

fn history_path(id: &str) -> PathBuf {
    Path::new(defs::MODULE_CONFIG_DIR)
        .join(id)
        .join(".install-paths")
}

// Keep device and inode across normal edits. Approval still checks ctime.
fn identity(token: &str) -> &str {
    token.rsplitn(3, ':').last().unwrap_or_default()
}

fn tracked(history: &Path, adb: &Path, tmp: &Path, mounts: &str) -> BTreeMap<String, PathBuf> {
    let mut result = BTreeMap::new();
    if !history.canonicalize().is_ok_and(|p| p == history) {
        return result;
    }
    let data = read_small(history, RECORD_LIMIT).unwrap_or_default();
    for line in data.lines().take(TRACK_LIMIT) {
        let Some((name, _)) = line.split_once(':') else {
            continue;
        };
        let path = Path::new(name);
        if eligible(path, adb, tmp)
            && let Some(token) = snapshot(path, mounts)
            && identity(&token) == line
        {
            result.insert(token, path.to_owned());
        }
    }
    result
}

fn record(
    before: &BTreeSet<PathBuf>,
    history: &Path,
    adb: &Path,
    tmp: &Path,
    mounts: &str,
) -> Result<()> {
    ensure!(!mounts.is_empty(), "Mount information unavailable");
    let after = inventory(adb, tmp)?;
    let mut records = tracked(history, adb, tmp, mounts);
    for path in after.difference(before) {
        if records.len() >= TRACK_LIMIT {
            break;
        }
        if eligible(path, adb, tmp)
            && let Some(token) = snapshot(path, mounts)
        {
            records.insert(token, path.clone());
        }
    }
    if records.is_empty() && !history.exists() {
        return Ok(());
    }
    let parent = history.parent().expect("module config directory");
    fs::create_dir_all(parent)?;
    ensure!(
        parent.canonicalize()? == parent,
        "Unexpected config directory"
    );
    let mut output = NamedTempFile::new_in(parent)?;
    for token in records.keys() {
        writeln!(output, "{}", identity(token))?;
    }
    output.persist(history)?;
    Ok(())
}

pub fn before_install() -> Result<BTreeSet<PathBuf>> {
    inventory(Path::new(defs::ADB_DIR), Path::new("/data/local/tmp"))
}

pub fn after_install(id: &str, before: &BTreeSet<PathBuf>) -> Result<()> {
    validate_module_id(id)?;
    record(
        before,
        &history_path(id),
        Path::new(defs::ADB_DIR),
        Path::new("/data/local/tmp"),
        &fs::read_to_string("/proc/self/mountinfo")?,
    )
}

fn candidates(id: &str) -> Result<BTreeMap<String, PathBuf>> {
    let adb = Path::new(defs::ADB_DIR);
    let tmp = Path::new("/data/local/tmp");
    let mounts = fs::read_to_string("/proc/self/mountinfo")?;
    let mut found = scan(id, adb, tmp, &mounts)?;
    for (token, path) in tracked(&history_path(id), adb, tmp, &mounts) {
        found.remove(&token);
        found.insert(format!("{token}:install"), path);
    }
    Ok(found)
}

// A matching name alone may predate installation. An install-time addition
// alone may be unrelated. Require both the recorded identity and a module link.
fn automatic(
    named: &BTreeMap<String, PathBuf>,
    installed: BTreeMap<String, PathBuf>,
    module: &Path,
) -> Vec<String> {
    let scripts: Vec<_> = [
        "post-fs-data.sh",
        "post-mount.sh",
        "service.sh",
        "boot-completed.sh",
        "action.sh",
        "uninstall.sh",
        "emulated-soft-reboot.sh",
    ]
    .into_iter()
    .filter_map(|file| read_small(&module.join(file), RECORD_LIMIT))
    .collect();
    installed
        .into_iter()
        .filter_map(|(token, path)| {
            let name = path.to_str()?;
            let referenced = scripts.iter().any(|script| {
                script
                    .lines()
                    .filter(|line| !line.trim_start().starts_with('#'))
                    .any(|line| {
                        line.split([
                            ' ', '\t', '\r', '"', '\'', '=', ';', '>', '<', '|', '(', ')',
                        ])
                        .any(|word| {
                            word == name
                                || word
                                    .strip_prefix(name)
                                    .is_some_and(|rest| rest.starts_with('/'))
                        })
                    })
            });
            (named.contains_key(&token) || referenced).then(|| format!("{token}:install"))
        })
        .collect()
}

pub fn mark_automatic(module: &Path, id: &str) -> Result<()> {
    let adb = Path::new(defs::ADB_DIR);
    let tmp = Path::new("/data/local/tmp");
    let mounts = fs::read_to_string("/proc/self/mountinfo")?;
    let named = scan(id, adb, tmp, &mounts)?;
    let installed = tracked(&history_path(id), adb, tmp, &mounts);
    let selected = automatic(&named, installed, module);
    mark(module, id, &selected)
}

pub fn list(id: &str) -> Result<()> {
    for token in candidates(id)?.keys() {
        println!("{token}");
    }
    Ok(())
}

fn plan_path(id: &str) -> PathBuf {
    Path::new(defs::MODULE_CONFIG_DIR)
        .join(id)
        .join(".uninstall-cleanup")
}

pub fn mark(module: &Path, id: &str, selected: &[String]) -> Result<()> {
    validate_module_id(id)?;
    if !selected.is_empty() {
        let allowed = candidates(id)?;
        ensure!(
            selected.iter().all(|s| allowed.contains_key(s)),
            "Cleanup entries changed. Review them again."
        );
    }
    save(module, &plan_path(id), selected)
}

// Keep approval outside the module. Reinstall and undo both remove the ticket.
fn save(module: &Path, plan: &Path, selected: &[String]) -> Result<()> {
    let mut marker = NamedTempFile::new_in(module)?;
    if !selected.is_empty() {
        let dir = plan.parent().expect("config directory");
        fs::create_dir_all(dir)?;
        ensure!(dir.canonicalize()? == dir, "Unexpected config path");
        let mut approval = NamedTempFile::new_in(dir)?;
        let ticket = approval
            .path()
            .file_name()
            .expect("temporary file")
            .to_string_lossy()
            .into_owned();
        write!(marker, "{ticket}")?;
        writeln!(approval, "{ticket}")?;
        for token in selected {
            writeln!(approval, "{token}")?;
        }
        approval.persist(plan)?;
    }
    marker.persist(module.join(defs::REMOVE_FILE_NAME))?;
    Ok(())
}

pub fn cancel(id: &str) {
    let plan = plan_path(id);
    if let Some(dir) = plan.parent()
        && dir.canonicalize().is_ok_and(|p| p == dir)
        && let Err(e) = fs::remove_file(plan)
        && e.kind() != std::io::ErrorKind::NotFound
    {
        log::warn!("Cannot clear cleanup request for {id}: {e}");
    }
}

fn read_small(path: &Path, limit: u64) -> Option<String> {
    let meta = path.symlink_metadata().ok()?;
    if !meta.is_file() || meta.len() > limit {
        return None;
    }
    fs::read_to_string(path).ok()
}

pub fn transfer(module: &Path, staged: &Path) -> Result<()> {
    let mut marker = NamedTempFile::new_in(staged)?;
    marker.write_all(ticket(module).as_bytes())?;
    marker.persist(staged.join(defs::REMOVE_FILE_NAME))?;
    Ok(())
}

fn ticket(module: &Path) -> String {
    read_small(&module.join(defs::REMOVE_FILE_NAME), 64).unwrap_or_default()
}

fn approved(module: &Path, plan: &Path) -> Vec<String> {
    let key = ticket(module);
    if key.is_empty() || !plan.canonicalize().is_ok_and(|p| p == plan) {
        return Vec::new();
    }
    let data = read_small(plan, RECORD_LIMIT).unwrap_or_default();
    let mut lines = data.lines();
    if lines.next() != Some(&key) {
        return Vec::new();
    }
    lines.map(str::to_owned).collect()
}

fn remove_selected(selected: &[String], current: &BTreeMap<String, PathBuf>) {
    for token in selected {
        let Some(path) = current.get(token) else {
            log::info!("Cleanup target missing or changed, skipping: {token}");
            continue;
        };
        let result = if path.is_dir() {
            fs::remove_dir_all(path)
        } else {
            fs::remove_file(path)
        };
        if let Err(e) = result {
            log::warn!("Cannot clean {}: {e}", path.display());
        }
    }
}

#[must_use]
pub fn pending(module: &Path, id: &str) -> Vec<String> {
    if validate_module_id(id).is_err() {
        return Vec::new();
    }
    approved(module, &plan_path(id))
}

pub fn finish(id: &str, selected: &[String]) -> Result<()> {
    if !selected.is_empty() {
        remove_selected(selected, &candidates(id)?);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::os::unix::fs::symlink;

    #[test]
    fn ignores_shared_paths_links_and_mounts() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let local_tmp = root.join("tmp");
        fs::create_dir(root.join("ksu"))?;
        fs::create_dir(root.join("demo"))?;
        fs::create_dir(root.join("demo2"))?;
        symlink(root.join("ksu"), root.join("demo.log"))?;
        symlink(root.join("ksu"), root.join("service.d"))?;
        fs::write(root.join("ksu/demo.sh"), "")?;
        let mounts = format!("1 0 0:1 / {}/demo/sub rw", root.display());
        assert!(scan("demo", &root, &local_tmp, &mounts)?.is_empty());
        assert!(scan("ksu", &root, &local_tmp, &mounts)?.is_empty());
        assert!(scan("../demo", &root, &local_tmp, &mounts).is_err());
        assert!(scan("demo", &root, &local_tmp, "").is_err());
        Ok(())
    }

    #[test]
    fn selected_only_and_undo_invalidates_approval() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let module = root.join("live");
        let staged = root.join("staged");
        let plan = root.join("configs/plan");
        let target = root.join("demo");
        let other = root.join("demo.json");
        for dir in [&module, &staged, &target] {
            fs::create_dir(dir)?;
        }
        fs::write(&other, "keep")?;
        symlink(&other, target.join("link"))?;
        let list = || scan("demo", &root, &root.join("tmp"), "1 0 0:1 / / rw");
        let entries = list()?;
        assert_eq!(entries.len(), 2);
        let selected = vec![
            entries
                .iter()
                .find(|(_, p)| **p == target)
                .unwrap()
                .0
                .clone(),
        ];
        save(&module, &plan, &selected)?;
        assert!(target.exists());
        fs::remove_file(module.join("remove"))?;
        assert_eq!(approved(&module, &plan), Vec::<String>::new());
        save(&module, &plan, &[])?;
        assert_eq!(approved(&module, &plan), Vec::<String>::new());
        save(&module, &plan, &selected)?;
        transfer(&module, &staged)?;
        remove_selected(&approved(&staged, &plan), &list()?);
        assert!(!target.exists());
        assert!(other.exists());
        Ok(())
    }

    #[test]
    fn skips_replaced_targets() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let file = root.join("service.d/demo.sh");
        fs::create_dir(root.join("service.d"))?;
        fs::write(&file, "old")?;
        let list = || scan("demo", &root, &root.join("tmp"), "1 0 0:1 / / rw");
        let selected: Vec<_> = list()?.into_keys().collect();
        assert_eq!(selected.len(), 1);
        fs::rename(&file, root.join("backup"))?;
        fs::write(&file, "new")?;
        remove_selected(&selected, &list()?);
        assert_eq!(fs::read_to_string(file)?, "new");
        Ok(())
    }

    #[test]
    fn records_additions_across_updates_without_claiming_existing_files() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let adb = root.join("adb");
        let scratch = root.join("tmp");
        let history = root.join("config/history");
        let mounts = "1 0 0:1 / / rw";
        fs::create_dir_all(adb.join("existing"))?;
        fs::create_dir(&scratch)?;
        fs::write(adb.join("old.json"), "old")?;
        let before = inventory(&adb, &scratch)?;
        fs::write(adb.join("old.json"), "modified")?;
        fs::write(adb.join("existing/new"), "")?;
        fs::create_dir(adb.join("different name"))?;
        fs::create_dir(adb.join("service.d"))?;
        fs::write(adb.join("service.d/start-helper.sh"), "")?;
        fs::write(adb.join("service.d/not-a-script"), "")?;
        fs::create_dir(adb.join("ksu"))?;
        symlink(adb.join("old.json"), scratch.join("link"))?;
        record(&before, &history, &adb, &scratch, mounts)?;
        let entries = || tracked(&history, &adb, &scratch, mounts);
        assert_eq!(entries().len(), 2);
        let before_update = inventory(&adb, &scratch)?;
        fs::write(scratch.join("custom.conf"), "test")?;
        record(&before_update, &history, &adb, &scratch, mounts)?;
        let new = entries();
        assert_eq!(new.len(), 3);
        assert!(new.values().any(|p| p == &adb.join("different name")));
        assert!(
            new.values()
                .any(|p| p == &adb.join("service.d/start-helper.sh"))
        );
        fs::rename(scratch.join("custom.conf"), scratch.join("backup"))?;
        fs::write(scratch.join("custom.conf"), "replacement")?;
        assert_eq!(entries().len(), 2);
        Ok(())
    }

    #[test]
    fn invalid_history_cannot_expand_scan_scope() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let history = root.join("history");
        let adb = root.join("adb");
        fs::create_dir_all(adb.join("ksu"))?;
        let paths = [
            root.join("outside"),
            adb.join("ksu"),
            adb.join("ksu/secret"),
        ];
        fs::write(&paths[0], "")?;
        fs::write(&paths[2], "")?;
        let mut file = fs::File::create(&history)?;
        for path in &paths {
            writeln!(file, "{}", identity(&snapshot(path, "").unwrap()))?;
        }
        assert_eq!(
            tracked(&history, &adb, &root.join("tmp"), "1 0 0:1 / / rw"),
            BTreeMap::new()
        );
        Ok(())
    }
    #[test]
    fn automatic_cleanup_requires_install_history_and_module_evidence() -> Result<()> {
        let temp = tempfile::tempdir()?;
        let root = temp.path().canonicalize()?;
        let adb = root.join("adb");
        let scratch = root.join("tmp");
        let history = root.join("config/history");
        let module = root.join("module");
        let mounts = "1 0 0:1 / / rw";
        fs::create_dir(&adb)?;
        fs::create_dir(&module)?;
        fs::write(adb.join("demo.log"), "preexisting")?;
        let before = inventory(&adb, &scratch)?;
        for name in ["demo", "custom", "cust", "unrelated"] {
            fs::create_dir(adb.join(name))?;
        }
        fs::write(
            module.join("service.sh"),
            format!(
                "DATA={}/custom/cache\n# {}/unrelated",
                adb.display(),
                adb.display()
            ),
        )?;
        record(&before, &history, &adb, &scratch, mounts)?;
        let named = scan("demo", &adb, &scratch, mounts)?;
        let installed = tracked(&history, &adb, &scratch, mounts);
        let selected = automatic(&named, installed, &module);
        assert_eq!(selected.len(), 2);
        for name in ["demo", "custom"] {
            let token = snapshot(&adb.join(name), mounts).unwrap();
            assert!(selected.contains(&format!("{token}:install")));
        }
        Ok(())
    }
}
