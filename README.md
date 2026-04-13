# SimpleGit — A Git implementation in Java

A simple Git implementation supporting the core workflow:
`init` · `add` · `commit` · `branch` · `checkout` · `log` · `status` · `merge` · `reset`

## Build

Requires **Java 17+** (JDK, not just JRE).

```bash
# Option 1: Python build script (recommended)
python build.py

# Option 2: Shell script (Linux/macOS)
chmod +x build.sh
./build.sh

# produces gitlet.jar
```

Or compile manually:
```bash
mkdir -p git
find . -name "*.java" | xargs javac -encoding UTF-8 -d .
```

## Usage

```bash
# Option 1: Run via JAR (recommended)
java -jar gitlet.jar <command>

# Option 2: Run class directly (after compiling to git/ directory)
java git.Main <command>

# Option 3: Run via Make (uses test-repo as working dir, enables DEBUG log)
make gitlet -- <command>
# equivalent to: java -DLogLevel=DEBUG -Duser.dir=$(pwd)/test-repo -jar gitlet.jar <command>

# shorthand alias (optional)
alias gitlet="java -jar /path/to/gitlet.jar"
# or
alias gitlet="java git.Main"

gitlet init                    # create .gitlet/ in current dir
gitlet add <file|dir>          # stage file(s)
gitlet status                  # show staged / unstaged / untracked
gitlet commit -m "message"     # record a snapshot
gitlet branch                  # list branches  (* = current)
gitlet branch <name>           # create new branch at HEAD
gitlet checkout <branch>       # switch branch + restore working dir
gitlet merge <branch>          # merge another branch into current
gitlet reset [--soft|--mixed|--hard] <commit>  # reset HEAD to a commit
gitlet log                     # walk commit history
```

## Architecture

```
Main.java         CLI argument parsing, dispatches to Repository
Repository.java   All git commands (init/add/commit/branch/checkout/log/status/merge/reset)
ObjectStore.java  Content-addressable store  → .gitlet/objects/<2>/<38>
Index.java        Staging area              → .gitlet/index
Commit.java       Commit serialisation / SHA-1 hashing
Merger.java       Three-way merge logic
MergeResult.java  Merge result (conflict info)
```

### Storage layout

```
.gitlet/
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
