-dontobfuscate

# Started by name with app_process, outside the app's own process.
-keep class io.github.novicek000.shizutethering.access.PrivilegedMain { *; }

# Instantiated by Shizuku in its own process.
-keep class io.github.novicek000.shizutethering.access.ShellService { *; }
