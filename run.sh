#!/bin/sh
cd "$(dirname "$0")" &&
javac -d out pillchecker/Gui.java pillchecker/*/*.java &&
cp pillchecker/*.properties pillchecker/*.csv out/pillchecker/ &&
java -cp out pillchecker.Gui
