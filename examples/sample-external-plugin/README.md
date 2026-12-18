# Sample External APK Plugin (Expanda Protocol v1)

This folder demonstrates how a standalone companion Android app integrates cleanly with Expanda without `DexClassLoader`, shared UIDs, or accessibility screen spying.

## How it works
1. Declare an exported `ContentProvider` with `<action android:name="dev.diego.expanda.action.PLUGIN_PROVIDER" />`.
2. Expanda's `<queries>` discovers installed providers matching that action.
3. The user sees the plugin in **Plugins → External Plugins** along with its requested capabilities (`PROVIDE_VARIABLES`, `PROVIDE_COMMANDS`, etc.) and signing certificate SHA-256 fingerprint, and explicitly approves it.
4. Once approved:
   - Use in templates via:
     ```yaml
     - trigger: ":greet"
       replace: "{{g}}"
       vars:
         - name: g
           type: plugin
           params:
             plugin: "ext.com.example.expanda.sampleplugin"
             key: "greeting"
     ```
   - Commands returned by `list_commands` appear in Expanda's Command Palette (`;;`) and execute via `run_command` with a strict **2-second timeout** and automatic **3-failure circuit breaker**.
