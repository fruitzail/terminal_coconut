// Runs as root on rooted phones. Four jobs:
//   enter ROOTFS CWD SRC:DST... -- PROGRAM ARGS...   start a program inside, with the phone's real root
//   own ROOTFS UID GID LIKE                          give every file to one owner, labelled like the file LIKE
//   remove ROOTFS                                    delete it
//   label FILE LIKE                                  let the app use a file that root made
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <ftw.h>
#include <limits.h>
#include <sched.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mount.h>
#include <sys/stat.h>
#include <sys/xattr.h>
#include <unistd.h>

static int fail(const char *what) { fprintf(stderr, "Coconut: %s: %s\n", what, strerror(errno)); return 126; }

static void folders(char *path) {
    for (char *p = path + 1; *p; p++) if (*p == '/') { *p = 0; mkdir(path, 0755); *p = '/'; }
}

static int bind_to(const char *root, const char *src, const char *dst) {
    struct stat s;
    char to[PATH_MAX];
    if (stat(src, &s) != 0) return 0; // Not every phone has everything.
    if (snprintf(to, sizeof to, "%s%s", root, dst) >= (int) sizeof to) return -1;
    folders(to);
    if (S_ISDIR(s.st_mode)) mkdir(to, 0755); else { int f = open(to, O_CREAT | O_WRONLY | O_CLOEXEC, 0644); if (f >= 0) close(f); }
    return mount(src, to, NULL, MS_BIND | MS_REC, NULL);
}

static int enter(int argc, char **argv) {
    char root[PATH_MAX];
    if (!realpath(argv[0], root)) return fail(argv[0]);
    // Nothing mounted here may ever be seen outside: the app deletes this folder when Linux is removed,
    // and /sdcard is about to appear inside it.
    if (unshare(CLONE_NEWNS) != 0) return fail("a private view of the storage was refused");
    if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL) != 0) return fail("the storage could not be made private");
    // App storage forbids devices and setuid programs. Inside, both are ordinary.
    if (mount(root, root, NULL, MS_BIND, NULL) != 0) return fail(root);
    if (mount(NULL, root, NULL, MS_BIND | MS_REMOUNT, NULL) != 0) return fail("mount options");
    // proot stores hard links as links to the outside path, so that path has to exist inside too.
    if (bind_to(root, root, root) != 0) return fail("links");
    if (strcmp(argv[0], root) != 0 && bind_to(root, root, argv[0]) != 0) return fail("links");
    if (bind_to(root, "/dev", "/dev") || bind_to(root, "/proc", "/proc") || bind_to(root, "/sys", "/sys")) return fail("system folders");
    int i = 2;
    for (; i < argc && strcmp(argv[i], "--") != 0; i++) {
        char *dst = strrchr(argv[i], ':');
        if (!dst) continue;
        *dst++ = 0;
        if (bind_to(root, argv[i], dst) != 0) fprintf(stderr, "Coconut: %s is not available here: %s\n", dst, strerror(errno));
    }
    if (i + 1 >= argc) { errno = EINVAL; return fail("no program"); }
    if (chroot(root) != 0) return fail("chroot");
    if (chdir(argv[1]) != 0 && chdir("/root") != 0 && chdir("/") != 0) return fail("folder");
    mkdir("/dev/shm", 01777);
    umask(022);
    execv(argv[i + 1], argv + i + 1);
    return fail(argv[i + 1]);
}

// A leftover mount would lead out of the folder, for example into /sdcard.
static int mounted_inside(const char *root) {
    char line[PATH_MAX * 2], at[PATH_MAX];
    size_t n = strlen(root);
    int found = 0;
    FILE *f = fopen("/proc/self/mountinfo", "re");
    if (!f) return 1;
    while (fgets(line, sizeof line, f)) if (sscanf(line, "%*s %*s %*s %*s %4095s", at) == 1 && strncmp(at, root, n) == 0 && (at[n] == '/' || at[n] == 0)) found = 1;
    fclose(f);
    return found;
}

static uid_t uid; static gid_t gid; static int flat; static char home[PATH_MAX + 32]; static char label[256]; static ssize_t label_size; static int failures;
static int own_one(const char *path, const struct stat *s, int type, struct FTW *w) {
    (void) w;
    if (type == FTW_NS) { failures++; return 0; }
    if (lchown(path, uid, gid) != 0) failures++;
    else if (S_ISREG(s->st_mode) && (s->st_mode & (S_ISUID | S_ISGID))) chmod(path, s->st_mode & 07777); // chown drops these
    // Coconut 0.2 unpacked everything as its owner's alone. Programs that do not run as root could then read nothing.
    if (flat && (S_ISDIR(s->st_mode) || S_ISREG(s->st_mode)) && strncmp(path, home, strlen(home)) != 0 && !strstr(path, "shadow") && !strstr(path, "private") && !strstr(path, "_key"))
        chmod(path, (s->st_mode & 07777) | (s->st_mode & 0500) >> 3 | (s->st_mode & 0500) >> 6);
    if (label_size > 0) lsetxattr(path, "security.selinux", label, label_size, 0);
    return 0;
}
static int remove_one(const char *path, const struct stat *s, int type, struct FTW *w) {
    (void) s; (void) type; (void) w;
    if (remove(path) != 0) failures++;
    return 0;
}

int main(int argc, char **argv) {
    if (argc >= 5 && strcmp(argv[1], "enter") == 0) return enter(argc - 2, argv + 2);
    char root[PATH_MAX];
    if (argc < 3 || !realpath(argv[2], root) || strlen(root) < 12) { errno = EINVAL; return fail("usage"); }
    if (mounted_inside(root)) { fprintf(stderr, "Coconut: something is still mounted in %s. Restart the phone and try again.\n", root); return 125; }
    if (argc == 6 && strcmp(argv[1], "own") == 0) {
        uid = (uid_t) strtoul(argv[3], NULL, 10); gid = (gid_t) strtoul(argv[4], NULL, 10);
        label_size = lgetxattr(argv[5], "security.selinux", label, sizeof label);
        struct stat s;
        char at[PATH_MAX + 32];
        snprintf(home, sizeof home, "%s/root", root);
        snprintf(at, sizeof at, "%s/etc/passwd", root);
        flat = uid == 0 && lstat(at, &s) == 0 && !(s.st_mode & 0044);
        nftw(root, own_one, 64, FTW_PHYS | FTW_MOUNT);
        // What unpacking cannot set. Without real root none of it has a meaning.
        const char *su[] = {"su", "sudo", "passwd", "mount", "umount", "newgrp", "gpasswd", "chsh", "chfn"};
        for (size_t i = 0; uid == 0 && i < sizeof su / sizeof *su; i++) {
            snprintf(at, sizeof at, "%s/usr/bin/%s", root, su[i]);
            if (lstat(at, &s) == 0 && S_ISREG(s.st_mode)) chmod(at, 04755);
        }
        snprintf(at, sizeof at, "%s/tmp", root); if (uid == 0) chmod(at, 01777);
        snprintf(at, sizeof at, "%s/var/tmp", root); if (uid == 0) chmod(at, 01777);
    } else if (strcmp(argv[1], "remove") == 0) nftw(root, remove_one, 64, FTW_PHYS | FTW_DEPTH | FTW_MOUNT);
    else if (argc == 4 && strcmp(argv[1], "label") == 0) {
        // What root makes lacks the app's own label, and Android then keeps the app from using it.
        label_size = lgetxattr(argv[3], "security.selinux", label, sizeof label);
        if (label_size > 0 && lsetxattr(root, "security.selinux", label, label_size, 0) != 0) return fail(root);
    }
    else { errno = EINVAL; return fail("usage"); }
    if (failures) { fprintf(stderr, "Coconut: %d files could not be changed\n", failures); return 1; }
    return 0;
}
