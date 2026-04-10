package git;

import git.hooks.*;

import java.util.List;

public class Main {
    private static final Logger log = Logger.getLogger(Main.class);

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
            System.out.println("   status      Show the working tree status");
            return;
        }

        HookRegistry hooks = new HookRegistry();
        Repository repo = new Repository(System.getProperty("user.dir"));
        String command = args[0];

        repo.setupHooks(hooks);

        List<HookOutput> results = hooks.execute(HookEvent.PRE_TOOL_USE, HookInput.of(HookEvent.PRE_TOOL_USE).toolName(command).build());

        try {
            switch (command) {
                case "init" -> {
                    repo.init();
                    System.out.println("Initialized empty Git repository in " + repo.getGitDir());
                }
                case "add" -> {
                    if (args.length < 2) {
                        System.out.println("usage: git add <file>");
                        return;
                    }
                    repo.add(args[1]);
                }
                case "commit" -> {
                    if (args.length < 3 || !args[1].equals("-m")) {
                        System.out.println("usage: git commit -m <message>");
                        return;
                    }
                    String hash = repo.commit(args[2]);
                    if (hash != null)
                        System.out.println("[" + repo.getCurrentBranch() + " " + hash.substring(0, 7) + "] " + args[2]);
                }
                case "branch" -> {
                    if (args.length < 2) repo.listBranches();
                    else {
                        repo.createBranch(args[1]);
                        System.out.println("Created branch '" + args[1] + "'");
                    }
                }
                case "checkout" -> {
                    if (args.length < 2) {
                        System.out.println("usage: git checkout <branch>");
                        return;
                    }
                    repo.checkout(args[1]);
                    System.out.println("Switched to branch '" + args[1] + "'");
                }
                case "log" -> repo.log();
                case "status" -> repo.status();
                default -> System.out.println("git: '" + command + "' is not a git command.");
            }
        } catch (Exception e) {
            System.err.println("error: " + e.getMessage());
        }

        hooks.execute(HookEvent.POST_TOOL_USE, HookInput.of(HookEvent.POST_TOOL_USE).toolName(command).build());
    }

    private static void setupLogger() {
        String level = System.getProperty("LogLevel");
        if (level != null) {
            Logger.setLevel(Logger.Level.valueOf(level));
        }
//        Logger.setLogFile("logs/git.log");
    }
}
