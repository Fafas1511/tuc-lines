@echo off
rem Εκκίνηση του TUC Lines στα Windows (JDK 17+ στο PATH)
cd /d %~dp0
if not exist config\app.properties (
  copy config\app.properties.example config\app.properties >nul
  echo Dimiourgithike to config\app.properties - symplirwste api.key=^<kleidi omadas^>
)
if not exist out (
  dir /s /b src\*.java > sources.txt
  javac -encoding UTF-8 -cp lib\tucmock-client.jar -d out @sources.txt
  del sources.txt
)
java -Dfile.encoding=UTF-8 -cp out;lib\tucmock-client.jar gr.tuc.tuclines.app.Main %*
