using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

// Small Windows GUI executable. All application logic lives in xcpc-launcher.jar.
internal static class NativeLauncher
{
    private static readonly object LogLock = new object();

    [STAThread]
    private static int Main(string[] args)
    {
        string root = AppDomain.CurrentDomain.BaseDirectory;
        string logs = Path.Combine(root, "launcher", "logs");
        string nativeLog = Path.Combine(logs, "native-launcher-" + Process.GetCurrentProcess().Id + ".log");
        Mutex instance = null;
        bool ownsInstance = false;
        try
        {
            bool checkJava = args.Length == 1 && args[0] == "--check-java";
            if (!checkJava)
            {
                string rootKey;
                using (var hash = SHA256.Create())
                    rootKey = BitConverter.ToString(hash.ComputeHash(Encoding.UTF8.GetBytes(Path.GetFullPath(root).TrimEnd('\\', '/').ToUpperInvariant()))).Replace("-", "").Substring(0, 24);
                instance = new Mutex(false, @"Local\XCPCResolverAssistant-" + rootKey);
                try { ownsInstance = instance.WaitOne(0, false); }
                catch (AbandonedMutexException) { ownsInstance = true; }
                if (!ownsInstance)
                {
                    MessageBox.Show("滚榜助手已经打开，请切换到现有窗口继续操作。", "XCPC 滚榜助手", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }
            }
            Directory.CreateDirectory(logs);
            string javaw = FindJava();
            if (javaw == null)
                throw new InvalidOperationException("未找到 Java 17 或更新版本。\n请安装 64 位 Java 17+，或把 JAVA_HOME 设置为 Java 安装目录，然后重新双击本程序。");

            if (checkJava)
            {
                File.WriteAllText(Path.Combine(logs, "native-check.txt"), javaw + Environment.NewLine, Encoding.UTF8);
                return 0;
            }

            string compatibilityJar = Path.Combine(root, "launcher", "compatibility.jar");
            string appJar = Path.Combine(root, "launcher", "xcpc-launcher.jar");
            string resolver = Path.Combine(root, "resolver-2.7.1470", "lib");
            if (!File.Exists(compatibilityJar) || !File.Exists(appJar) || !File.Exists(Path.Combine(resolver, "resolver.jar")))
                throw new FileNotFoundException("启动文件不完整。请将本程序与 launcher 和 resolver-2.7.1470 文件夹放在同一目录。");

            string arguments = "-Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -cp "
                + Quote(compatibilityJar + ";" + appJar + ";" + Path.Combine(resolver, "*")) + " xcpc.Launcher";
            foreach (string arg in args) arguments += " " + Quote(arg);

            using (var output = new StreamWriter(new FileStream(nativeLog, FileMode.Append, FileAccess.Write, FileShare.ReadWrite), new UTF8Encoding(false)))
            using (var child = new Process())
            {
                output.AutoFlush = true;
                output.WriteLine("\n[" + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "] 启动：" + javaw);
                child.StartInfo = new ProcessStartInfo(javaw, arguments) {
                    WorkingDirectory = root,
                    UseShellExecute = false,
                    CreateNoWindow = true,
                    WindowStyle = ProcessWindowStyle.Normal,
                    RedirectStandardOutput = true,
                    RedirectStandardError = true,
                    StandardOutputEncoding = Encoding.UTF8,
                    StandardErrorEncoding = Encoding.UTF8
                };
                DataReceivedEventHandler receive = delegate(object sender, DataReceivedEventArgs e) {
                    if (e.Data == null) return;
                    lock (LogLock) output.WriteLine(e.Data);
                };
                child.OutputDataReceived += receive;
                child.ErrorDataReceived += receive;
                child.Start();
                child.BeginOutputReadLine();
                child.BeginErrorReadLine();
                child.WaitForExit();
                if (child.ExitCode != 0)
                {
                    ShowError("滚榜助手未能正常运行（退出码 " + child.ExitCode + "）。\n详细信息已保存到：\n" + nativeLog + "\n" + Path.Combine(logs, "launcher.log"));
                }
                return child.ExitCode;
            }
        }
        catch (Exception e)
        {
            try { File.AppendAllText(nativeLog, DateTime.Now.ToString("s") + " " + e + Environment.NewLine, Encoding.UTF8); } catch { }
            ShowError(e.Message);
            return 1;
        }
        finally
        {
            if (ownsInstance) instance.ReleaseMutex();
            if (instance != null) instance.Dispose();
        }
    }

    private static void ShowError(string message)
    {
        MessageBox.Show(message, "XCPC 滚榜助手", MessageBoxButtons.OK, MessageBoxIcon.Error);
    }

    private static string FindJava()
    {
        var candidates = new List<string>();
        AddHome(candidates, Environment.GetEnvironmentVariable("JAVA_HOME"));
        // Prefer real installations over Oracle's PATH redirectors, which may hang.
        foreach (RegistryView view in new[] { RegistryView.Registry64, RegistryView.Registry32 })
            foreach (RegistryHive hive in new[] { RegistryHive.LocalMachine, RegistryHive.CurrentUser })
                foreach (string family in new[] { "JDK", "Java Development Kit", "JRE", "Java Runtime Environment" })
                    try
                    {
                        using (RegistryKey baseKey = RegistryKey.OpenBaseKey(hive, view))
                        using (RegistryKey familyKey = baseKey.OpenSubKey(@"SOFTWARE\JavaSoft\" + family))
                        {
                            if (familyKey == null) continue;
                            AddHome(candidates, familyKey.GetValue("JavaHome") as string);
                            string current = familyKey.GetValue("CurrentVersion") as string;
                            if (current != null)
                                using (RegistryKey currentKey = familyKey.OpenSubKey(current))
                                    if (currentKey != null) AddHome(candidates, currentKey.GetValue("JavaHome") as string);
                            foreach (string version in familyKey.GetSubKeyNames())
                                using (RegistryKey key = familyKey.OpenSubKey(version))
                                    if (key != null) AddHome(candidates, key.GetValue("JavaHome") as string);
                        }
                    }
                    catch { }

        foreach (string programFiles in new[] { Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), Environment.GetEnvironmentVariable("ProgramW6432") })
            foreach (string family in new[] { "Java", "Eclipse Adoptium", "Microsoft", "Amazon Corretto", "BellSoft", "Zulu" })
                try
                {
                    if (String.IsNullOrEmpty(programFiles)) continue;
                    string familyPath = Path.Combine(programFiles, family);
                    if (!Directory.Exists(familyPath)) continue;
                    AddHome(candidates, familyPath);
                    foreach (string home in Directory.GetDirectories(familyPath)) AddHome(candidates, home);
                }
                catch { }

        foreach (string directory in (Environment.GetEnvironmentVariable("PATH") ?? "").Split(';'))
            try
            {
                string path = directory.Trim().Trim('"');
                if (path.Length > 0 && path.IndexOf("Oracle\\Java\\javapath", StringComparison.OrdinalIgnoreCase) < 0)
                    candidates.Add(Path.Combine(path, "javaw.exe"));
            }
            catch { }

        var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach (string candidate in candidates)
        {
            if (!seen.Add(candidate) || !File.Exists(candidate)) continue;
            if (IsSupported(candidate)) return candidate;
        }
        return null;
    }

    private static void AddHome(List<string> candidates, string home)
    {
        if (!String.IsNullOrWhiteSpace(home)) candidates.Add(Path.Combine(home.Trim().Trim('"'), "bin", "javaw.exe"));
    }

    private static bool IsSupported(string javaw)
    {
        string java = Path.Combine(Path.GetDirectoryName(javaw), "java.exe");
        if (!File.Exists(java)) return false;
        try
        {
            using (var process = Process.Start(new ProcessStartInfo(java, "-version") {
                UseShellExecute = false, CreateNoWindow = true, WindowStyle = ProcessWindowStyle.Hidden,
                RedirectStandardError = true, RedirectStandardOutput = true
            }))
            {
                if (!process.WaitForExit(4000)) { try { process.Kill(); } catch { } return false; }
                string version = process.StandardError.ReadToEnd() + process.StandardOutput.ReadToEnd();
                Match match = Regex.Match(version, "version\\s+\"(?<major>[0-9]+)(?:\\.(?<minor>[0-9]+))?");
                if (!match.Success) return false;
                int major = Int32.Parse(match.Groups["major"].Value);
                if (major == 1 && match.Groups["minor"].Success) major = Int32.Parse(match.Groups["minor"].Value);
                return process.ExitCode == 0 && major >= 17 && version.IndexOf("64-Bit", StringComparison.OrdinalIgnoreCase) >= 0;
            }
        }
        catch { return false; }
    }

    private static string Quote(string value)
    {
        // Windows CommandLineToArgvW quoting, including trailing backslashes.
        var result = new StringBuilder("\"");
        int slashes = 0;
        foreach (char c in value)
        {
            if (c == '\\') { slashes++; continue; }
            if (c == '"') result.Append('\\', slashes * 2 + 1);
            else result.Append('\\', slashes);
            slashes = 0;
            result.Append(c);
        }
        result.Append('\\', slashes * 2);
        return result.Append('"').ToString();
    }
}
