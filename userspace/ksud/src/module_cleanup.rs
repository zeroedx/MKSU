//! Optional cleanup for manual uninstalls. Names suggest candidates, never ownership.
//! Only delete entries selected by the user and still matching the original snapshot.
use crate::{defs, module::validate_module_id};
use anyhow::{Result, ensure};
use std::{
    collections::BTreeMap,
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
    for stage in [
        "post-fs-data",
        "post-mount",
        "service",
        "boot-completed",
        "emulated-soft-reboot",
        "initrc",
    ] {
        let ext = if stage == "initrc" { "rc" } else { "sh" };
        let path = adb.join(format!("{stage}.d/{id}.{ext}"));
        if path.is_file() {
            add(path);
        }
    }
    Ok(found)
}

fn candidates(id: &str) -> Result<BTreeMap<String, PathBuf>> {
    scan(
        id,
        Path::new(defs::ADB_DIR),
        Path::new("/data/local/tmp"),
        &fs::read_to_string("/proc/self/mountinfo")?,
    )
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
    let data = read_small(plan, 16384).unwrap_or_default();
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
}
