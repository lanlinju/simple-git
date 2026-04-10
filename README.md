# SimpleGit — A Git implementation in Java

A from-scratch Git implementation supporting the core workflow:
`init` · `add` · `commit` · `branch` · `checkout` · `log` · `status`

## Build

Requires **Java 17+** (JDK, not just JRE).

```bash
chmod +x build.sh
./build.sh
# produces git-simple.jar
```

Or compile manually:
```bash
mkdir -p out
find src -name "*.java" | xargs javac -d out
```

## Usage

```bash
# shorthand alias (optional)
alias git-s="java -jar /path/to/git-simple.jar"

git-s init                    # create .git/ in current dir
git-s add <file|dir>          # stage file(s)
git-s status                  # show staged / unstaged / untracked
git-s commit -m "message"     # record a snapshot
git-s branch                  # list branches  (* = current)
git-s branch <name>           # create new branch at HEAD
git-s checkout <branch>       # switch branch + restore working dir
git-s log                     # walk commit history
```

## Architecture

```
Main.java         CLI argument parsing, dispatches to Repository
Repository.java   All git commands (init/add/commit/branch/checkout/log/status)
ObjectStore.java  Content-addressable store  → .git/objects/<2>/<38>
Index.java        Staging area              → .git/index
Commit.java       Commit serialisation / SHA-1 hashing
```

### Storage layout

```
.git/
  HEAD                # "ref: refs/heads/main"
  index               # staged snapshot: "path hash\n" lines
  objects/
    ab/
      cdef1234...     # raw bytes of blob or commit
  refs/
    heads/
      main            # commit hash
      dev             # commit hash
```

### Design notes

| Concept | Implementation |
|---|---|
| Blob | Raw file bytes stored by SHA-1 |
| Tree | Flat text map `path hash\n` — stored as a blob |
| Commit | Text header + message, stored by SHA-1 |
| Branch | Plain text file containing a commit hash |
| HEAD | Points to current branch ref |
| Index | Plain text file mapping path → blob hash |

Checkout restores working directory files from the blob store.  
Status compares HEAD-tree → index → disk.
