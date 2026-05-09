#!/bin/bash
cd src/exporter
mvn compile
mvn exec:java -Dexec.mainClass="osrs.FrameExtractor"
