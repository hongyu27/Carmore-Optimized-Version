import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import javax.swing.JFileChooser;
import javax.swing.filechooser.FileNameExtensionFilter;

/** The Android SDK signer handles all key material and password prompts locally. */
public final class SignCarMore {
    private static final String R18 = "f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535";
    private static final String TOOL_HASH = "3716d9311e55d2b0918a2fd9d54ba9e406c5f6abeea700b287f11259bc163dec";
    private static final Path TOOL = Paths.get("tools", "apksigner.jar");
    private static final Path INPUT = Paths.get("tools", "CarMore-111.unsigned");
    private static final Path OUTPUT = Paths.get("CarMore-v1.1-R40-Release.apk");

    private static void check(Path path, String expected) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        StringBuilder actual = new StringBuilder();
        for (byte value : digest) actual.append(String.format("%02x", value & 255));
        if (!expected.equals(actual.toString())) throw new IOException("文件校验失败，请重新解压完整测试包。");
    }

    private static ProcessBuilder signer(String... args) {
        String exe = File.separatorChar == '\\' ? "java.exe" : "java";
        List<String> cmd = new ArrayList<>(Arrays.asList(
            Paths.get(System.getProperty("java.home"), "bin", exe).toString(), "-jar", TOOL.toString()));
        cmd.addAll(Arrays.asList(args));
        return new ProcessBuilder(cmd);
    }

    private static void verify(Path apk, boolean android81) throws Exception {
        List<String> args = new ArrayList<>(Arrays.asList("verify", "--print-certs"));
        if (android81) Collections.addAll(args, "--min-sdk-version", "27", "--max-sdk-version", "27");
        args.add(apk.toString());
        Process process = signer(args.toArray(new String[0])).redirectErrorStream(true).start();
        List<String> hashes = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            String marker = " certificate SHA-256 digest: ";
            while ((line = in.readLine()) != null) {
                if (line.startsWith("Signer #") && line.contains(marker))
                    hashes.add(line.substring(line.indexOf(marker) + marker.length()).trim());
            }
        }
        if (process.waitFor() != 0 || !hashes.equals(Collections.singletonList(R18)))
            throw new IOException("未通过原签名检查。请确认选择的是之前给 103 签名的 R18 文件。");
    }

    public static void main(String[] args) {
        try {
            check(TOOL, TOOL_HASH);
            if (args.length == 2 && args[0].equals("--verify")) {
                verify(Paths.get(args[1]), false);
                verify(Paths.get(args[1]), true);
                System.out.println("原签名和安卓 8.1 验签均通过。");
                return;
            }
            String hash = Files.readAllLines(Paths.get("tools", "input.sha256")).get(0).trim();
            check(INPUT, hash);
            if (args.length == 1 && args[0].equals("--check")) {
                System.out.println("测试包和签名工具完整。");
                return;
            }
            if (Files.exists(OUTPUT)) throw new IOException("目录中已有签好的 APK，请先把旧文件移到别处。");
            JFileChooser chooser = new JFileChooser();
            chooser.setDialogTitle("请选择原来给 103 签名的 R18 文件");
            chooser.setFileFilter(new FileNameExtensionFilter("签名文件", "jks", "keystore", "p12"));
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
                System.out.println("已取消，没有生成安装包。");
                return;
            }
            System.out.println("请在下方输入原签名密码，按回车。输入时屏幕可能不显示字符。");
            Path temp = Files.createTempFile(Paths.get("tools"), "local-", ".tmp");
            try {
                int result = signer("sign", "--ks", chooser.getSelectedFile().getAbsolutePath(),
                    "--v4-signing-enabled", "false", "--out", temp.toString(), INPUT.toString())
                    .inheritIO().start().waitFor();
                if (result != 0) throw new IOException("签名未完成，请核对原签名文件和密码。");
                verify(temp, false);
                verify(temp, true);
                Files.move(temp, OUTPUT);
            } finally {
                Files.deleteIfExists(temp);
            }
            System.out.println("原签名检查通过。请将本目录下的 " + OUTPUT + " 复制到 U 盘。");
        } catch (Exception error) {
            System.err.println("没有生成可安装的新包。" + error.getMessage());
            System.exit(1);
        }
    }
}
