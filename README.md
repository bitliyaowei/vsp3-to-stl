# VSP3 转 STL

这是通过脚本将VSP3转换为STL，库中稍微复杂一点，你也可以不看库，看下方的简易版教程。

## 简述

该功能仅依赖两个核心文件：

1. **`vspscript.exe`**：我提取自 `OpenVSP-3.51.3-win64-Python3.13` 。
2. **`convert.as`**：自定义的 AngelScript 转换脚本。

## 核心转换脚本 (`convert.as`)

```angelscript
void main() {
    // 1. 定义输入输出的绝对路径
    // 【注意】：vspscript.exe 底层的 XML 解析器对相对路径支持极差，必须使用绝对路径！
    // 另外，路径分隔符统一使用正斜杠 '/'，以防止 Windows 反斜杠 '\' 被误判为转义字符。
    string inputFile = "E:/MyProjectTask/test.vsp3";
    string outputFile = "E:/MyProjectTask/test_preview.stl";

    // 2. 读取 VSP3 模型文件
    // 这一步仅仅是将模型的参数和拓扑结构加载到内存中，此时还没有生成可视化的三角网格。
    ReadVSPFile(inputFile);
    
    // 3. 【核心步骤】刷新几何缓存
    // 必须调用 Update() 强制引擎重新计算并生成最新的三角网格（Mesh）。
    // 如果漏掉这一步，导出的 STL 文件将是空的或损坏的，前端预览时会报 'Offset is outside the bounds of the DataView' 错误。
    Update(); 

    // 4. 导出为 STL 格式
    // 参数说明：
    // 1. outputFile : 导出的目标文件绝对路径
    // 2. 0          : Set 索引，0 代表默认的几何体集合
    // 3. 2          : 导出格式常量。【关键】：2 代表 STL 格式（1 是 NASCART 格式，传错会导致文件损坏）
    ExportFile(outputFile, 0, 2); 

    // 5. 打印成功日志，方便后端 Java 进程捕获并确认转换状态
    Print("Export successful!");
}
```

## 运行命令

```bash
./vspscript.exe -script "E:/MyProjectTask/convert.as"
```

