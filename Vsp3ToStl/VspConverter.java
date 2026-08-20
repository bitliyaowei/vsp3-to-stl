package Vsp3ToStl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * VSP3 → STL 格式转换工具。
 * <p>
 * 通过调用 OpenVSP 的 vspscript.exe 引擎，执行 AngelScript 脚本，
 * 将 OpenVSP 的 .vsp3 飞机模型文件导出为 .stl 三维网格文件。
 * </p>
 *
 * <h3>vspscript.exe 路径配置（按优先级）：</h3>
 * <ol>
 *   <li>系统属性 {@code vsp.script.exe}（JVM 参数 {@code -Dvsp.script.exe=...}）</li>
 *   <li>环境变量 {@code VSP_SCRIPT_EXE}</li>
 *   <li>类所在目录下的 {@code vspscript.exe}（默认，适用于本项目自带 exe 的场景）</li>
 * </ol>
 *
 * <h3>使用方式：</h3>
 * <ul>
 *   <li>命令行参数：args[0] = 输入 .vsp3 路径，args[1] = 输出 .stl 路径（可选）</li>
 *   <li>无参数时：默认使用同目录下的 airplane.vsp3</li>
 * </ul>
 */
public class VspConverter {

    /** 外部进程最大等待超时时间（秒） */
    private static final long PROCESS_TIMEOUT_SECONDS = 120;

    /** 模板文件所在目录（与当前类同目录） */
    private static final String BASE_DIR;

    /** vspscript.exe 的实际路径 */
    private static final String VSP_SCRIPT_EXE;

    /** AngelScript 转换模板路径 */
    private static final String TEMPLATE_PATH;

    static {
        BASE_DIR = resolveBaseDir();
        VSP_SCRIPT_EXE = resolveVspScriptExe();
        TEMPLATE_PATH = Paths.get(BASE_DIR, "convert_template.as").toString();
    }

    /**
     * 解析工作目录。
     * <p>
     * 优先使用类所在的源码目录（确保能找到模板文件），
     * 兼容 IDE 运行和 jar 包运行两种场景。
     * </p>
     */
    private static String resolveBaseDir() {
        try {
            java.net.URL codeSource = VspConverter.class.getProtectionDomain()
                    .getCodeSource().getLocation();
            Path basePath = Paths.get(codeSource.toURI());

            // IDE 运行时，编译输出通常在 out/ 或 classes/ 下，
            // 需要回退到源码目录 src/Vsp3ToStl 以找到模板和 exe
            if (basePath.endsWith("out") || basePath.endsWith("classes")
                    || !Files.exists(basePath.resolve("convert_template.as"))) {
                basePath = Paths.get(System.getProperty("user.dir"), "src", "Vsp3ToStl");
            }
            return basePath.toString();
        } catch (Exception e) {
            return Paths.get(System.getProperty("user.dir"), "src", "Vsp3ToStl").toString();
        }
    }

    /**
     * 解析 vspscript.exe 路径。
     * <p>
     * 查找优先级：系统属性 > 环境变量 > 默认位置（BASE_DIR 下）
     * </p>
     */
    private static String resolveVspScriptExe() {
        // 1. 系统属性：-Dvsp.script.exe="C:/OpenVSP/vspscript.exe"
        String fromProperty = System.getProperty("vsp.script.exe");
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty;
        }

        // 2. 环境变量：VSP_SCRIPT_EXE
        String fromEnv = System.getenv("VSP_SCRIPT_EXE");
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv;
        }

        // 3. 默认：与当前类同目录
        return Paths.get(BASE_DIR, "vspscript.exe").toString();
    }

    /**
     * 将 .vsp3 文件转换为 .stl 文件。
     *
     * @param vsp3FilePath  输入的 .vsp3 文件路径
     * @param outputStlPath 输出的 .stl 文件路径；为 null 或空时，自动生成同名 .stl 文件
     * @return 转换成功返回 true，否则返回 false
     */
    public static boolean convertToStl(String vsp3FilePath, String outputStlPath) {
        if (!validateInput(vsp3FilePath)) {
            return false;
        }

        Path inputPath = Paths.get(vsp3FilePath).toAbsolutePath().normalize();
        String absoluteVspPath = inputPath.toString().replace("\\", "/");
        String stlFilePath = resolveOutputPath(inputPath, outputStlPath);

        System.out.println("📂 输入文件: " + absoluteVspPath);
        System.out.println("📂 输出文件: " + stlFilePath);

        // 使用 UUID 生成临时脚本，支持并发转换互不干扰
        String tempScriptPath = Paths.get(BASE_DIR,
                "temp_convert_" + UUID.randomUUID().toString().substring(0, 8) + ".as"
        ).toString();

        if (!generateScript(absoluteVspPath, stlFilePath, tempScriptPath)) {
            return false;
        }

        try {
            boolean exportSuccess = executeConversion(tempScriptPath);
            return evaluateResult(exportSuccess, stlFilePath);
        } catch (Exception e) {
            System.err.println("❌ 转换过程发生异常: " + e.getMessage());
            e.printStackTrace();
            return false;
        } finally {
            cleanupTempScript(tempScriptPath);
        }
    }

    /**
     * 校验输入文件是否存在且为 .vsp3 格式，同时检查模板和引擎是否可用。
     */
    private static boolean validateInput(String vsp3FilePath) {
        Path inputPath = Paths.get(vsp3FilePath).toAbsolutePath().normalize();

        if (!Files.exists(inputPath)) {
            System.err.println("❌ 输入文件不存在: " + inputPath);
            return false;
        }
        if (!inputPath.getFileName().toString().endsWith(".vsp3")) {
            System.err.println("❌ 输入文件不是 .vsp3 格式: " + inputPath);
            return false;
        }
        if (!Files.exists(Paths.get(TEMPLATE_PATH))) {
            System.err.println("❌ 模板文件不存在: " + TEMPLATE_PATH);
            return false;
        }
        if (!Files.exists(Paths.get(VSP_SCRIPT_EXE))) {
            System.err.println("❌ vspscript.exe 不存在: " + VSP_SCRIPT_EXE);
            System.err.println("💡 请通过以下方式之一配置路径：");
            System.err.println("   1. JVM 参数: -Dvsp.script.exe=\"<vspscript.exe 的完整路径>\"");
            System.err.println("   2. 环境变量: VSP_SCRIPT_EXE=<vspscript.exe 的完整路径>");
            System.err.println("   3. 将 vspscript.exe 放到: " + BASE_DIR);
            return false;
        }
        return true;
    }

    /**
     * 解析输出 STL 文件路径。
     */
    private static String resolveOutputPath(Path inputPath, String outputStlPath) {
        if (outputStlPath != null && !outputStlPath.isBlank()) {
            return Paths.get(outputStlPath).toAbsolutePath().normalize()
                    .toString().replace("\\", "/");
        }
        return inputPath.getParent().resolve(
                inputPath.getFileName().toString().replace(".vsp3", ".stl")
        ).toString().replace("\\", "/");
    }

    /**
     * 读取 AngelScript 模板，替换占位符后写入临时脚本文件。
     */
    private static boolean generateScript(String absoluteVspPath, String stlFilePath,
                                          String tempScriptPath) {
        try {
            String template = Files.readString(Paths.get(TEMPLATE_PATH), StandardCharsets.UTF_8);
            String scriptContent = template
                    .replace("{{INPUT_PATH}}", absoluteVspPath)
                    .replace("{{OUTPUT_PATH}}", stlFilePath);

            Files.writeString(Paths.get(tempScriptPath), scriptContent);
            System.out.println("📝 临时脚本已生成: " + tempScriptPath);
            return true;
        } catch (IOException e) {
            System.err.println("❌ 生成临时脚本失败: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /**
     * 调用 vspscript.exe 执行 AngelScript 转换脚本，并读取进程输出。
     */
    private static boolean executeConversion(String tempScriptPath) {
        ProcessBuilder pb = new ProcessBuilder(VSP_SCRIPT_EXE, "-script", tempScriptPath);
        pb.redirectErrorStream(true);

        try {
            Process process = pb.start();

            boolean exportSuccess = false;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println("[OpenVSP] " + line);
                    if (line.contains("Export successful")) {
                        exportSuccess = true;
                    }
                }
            }

            boolean finished = process.waitFor(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                System.err.println("❌ 转换超时（超过 " + PROCESS_TIMEOUT_SECONDS + " 秒）");
                return false;
            }

            int exitCode = process.exitValue();
            System.out.println("🔧 OpenVSP 进程退出码: " + exitCode);
            return exportSuccess;

        } catch (IOException e) {
            System.err.println("❌ 启动 vspscript.exe 失败: " + e.getMessage());
            e.printStackTrace();
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("❌ 转换被中断");
            return false;
        }
    }

    /**
     * 评估转换结果：检查导出标志和输出文件是否有效。
     */
    private static boolean evaluateResult(boolean exportSuccess, String stlFilePath) throws IOException {
        Path stlPath = Paths.get(stlFilePath);
        boolean fileValid = Files.exists(stlPath) && Files.size(stlPath) > 0;

        if (!fileValid) {
            System.err.println("❌ 转换失败，STL 文件未生成或为空");
            return false;
        }

        if (exportSuccess) {
            System.out.println("✅ 转换成功，STL 文件大小: " + Files.size(stlPath) + " bytes");
        } else {
            System.out.println("⚠️ 未检测到成功标志，但 STL 文件已生成，视为成功");
        }
        return true;
    }

    /**
     * 清理运行时生成的临时 AngelScript 脚本文件。
     */
    private static void cleanupTempScript(String tempScriptPath) {
        try {
            Path tempScript = Paths.get(tempScriptPath);
            if (Files.exists(tempScript)) {
                Files.delete(tempScript);
                System.out.println("🧹 临时脚本已清理");
            }
        } catch (IOException e) {
            System.err.println("⚠️ 清理临时脚本失败: " + e.getMessage());
        }
    }

    /**
     * 程序入口。支持命令行参数指定输入/输出路径。
     *
     * @param args args[0] = 输入 .vsp3 路径，args[1] = 输出 .stl 路径（可选）
     */
    public static void main(String[] args) {
        String inputPath;
        String outputPath = null;

        if (args.length >= 1) {
            inputPath = args[0];
            if (args.length >= 2) {
                outputPath = args[1];
            }
        } else {
            inputPath = Paths.get(BASE_DIR, "airplane.vsp3").toString();
        }

        System.out.println("========== VSP3 → STL 转换工具 ==========");
        System.out.println("输入文件: " + inputPath);
        System.out.println("输出文件: " + (outputPath != null ? outputPath : "（自动生成同名 .stl）"));
        System.out.println("引擎路径: " + VSP_SCRIPT_EXE);

        boolean success = convertToStl(inputPath, outputPath);
        System.out.println("转换结果: " + (success ? "✅ 成功" : "❌ 失败"));
        System.out.println("==========================================");
    }
}