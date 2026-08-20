void main() {
    string inputFile = "D:/MyJava/javaproject/myproject/src/Vsp3ToStl/airplane.vsp3";
    string outputFile = "D:/MyJava/javaproject/myproject/src/Vsp3ToStl/airplane.stl";

    Print("Converting: " + inputFile);
    Print("Output to: " + outputFile);

    ReadVSPFile(inputFile);
    Update(); 
    ExportFile(outputFile, 0, 2); 

    Print("Export successful!");
}