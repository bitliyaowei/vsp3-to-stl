void main() {
    string inputFile = "{{INPUT_PATH}}";
    string outputFile = "{{OUTPUT_PATH}}";

    Print("Converting: " + inputFile);
    Print("Output to: " + outputFile);

    ReadVSPFile(inputFile);
    Update(); 
    ExportFile(outputFile, 0, 2); 

    Print("Export successful!");
}