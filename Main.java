package git;

import java.util.Arrays;

public class Main {
    public static void main(String[] args) {
        setupLogger();

        if (args.length == 0) {
            System.out.println("usage: git <command> [<args>]");
            System.out.println();
            System.out.println("Commands:");
            System.out.println("   init        Create an empty Git repository");
            System.out.println("   add         Add file contents to the index");
            System.out.println("   commit      Record changes to the repository");
            System.out.println("   branch      List, create, or delete branches");
            System.out.println("   checkout    Switch branches");
            System.out.println("   log         Show commit logs");
            System.out.println("   merge       Join two branches together");
            System.out.println("   reset       Reset HEAD to a specific commit");
            System.out.println("   status      Show the working tree status");
            return;
        }

        Repository repo = new Repository(System.getProperty("user.dir"));
        String command = args[0];

        try {
            switch (command) {
                case "init" -> {
                    repo.init();
                    System.out.println("Initialized empty Git repository in " + repo.getGitDir());
                }
                case "add" -> {
                    if (args.length < 2) { System.out.println("usage: git add <file>"); return; }
                    repo.add(args[1]);
                }
                case "commit" -> {
                    if (args.length < 3 || !args[1].equals("-m")) { System.out.println("usage: git commit -m <message>"); return; }
                    String message = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                    String hash = repo.commit(message);
                    if (hash != null) System.out.println("[" + repo.getCurrentBranch() + " " + hash.substring(0, 7) + "] " + message);
                }
                case "branch" -> {
                    if (args.length < 2) repo.listBranches();
                    else { repo.createBranch(args[1]); System.out.println("Created branch '" + args[1] + "'"); }
                }
                case "checkout" -> {
                    if (args.length < 2) { System.out.println("usage: git checkout <branch>"); return; }
                    repo.checkout(args[1]);
                    System.out.println("Switched to branch '" + args[1] + "'");
                }
                case "merge" -> {
                    if (args.length < 2) { System.out.println("usage: git merge <branch>"); return; }
                    repo.merge(args[1]);
                }
                case "reset" -> {
                    if (args.length < 2) { System.out.println("usage: git reset [--soft|--mixed|--hard] <commit>"); return; }
                    // 解析可选的 mode 标志
                    Repository.ResetMode mode = Repository.ResetMode.MIXED;
                    String target;
                    if (args[1].startsWith("--")) {
                        mode = switch (args[1]) {
                            case "--soft"  -> Repository.ResetMode.SOFT;
                            case "--hard"  -> Repository.ResetMode.HARD;
                            default        -> Repository.ResetMode.MIXED;
                        };
                        if (args.length < 3) { System.out.println("usage: git reset [--soft|--mixed|--hard] <commit>"); return; }
                        target = args[2];
                    } else {
                        target = args[1];
                    }
                    repo.reset(target, mode);
                }
                case "log" -> repo.log();
                case "status" -> repo.status();
                default -> System.out.println("git: '" + command + "' is not a git command.");
            }
        } catch (Exception e) {
            System.err.println("error: " + e.getMessage());
        }
    }

    private static void setupLogger() {
        String level = System.getProperty("LogLevel");
        if (level != null) {
            Logger.setLevel(Logger.Level.valueOf(level));
        }
//        Logger.setLogFile("logs/git.log");
    }
}
