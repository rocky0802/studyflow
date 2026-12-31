[CmdletBinding(SupportsShouldProcess)]
param(
    [ValidateRange(1,65535)][int]$BackendPort = 8080,
    [ValidateRange(1,65535)][int]$FrontendPort = 5173,
    [switch]$Nio2,
    [switch]$IsolatedH2,
    [switch]$SkipBuild,
    [string]$Maven = 'mvn.cmd',
    [string[]]$MavenOptions = @(),
    [string]$Java = 'java.exe',
    [string]$H2Jar
)

. "$PSScriptRoot/dev-common.ps1"
if ($BackendPort -eq $FrontendPort) { throw 'Backend and frontend ports must differ.' }
if (!$PSCmdlet.ShouldProcess('StudyFlow development services', 'Build and start')) { return }
$lock = Open-DevLock
$launched = @()
try {
    foreach ($name in 'frontend','backend') {
        if (Get-DevProcess $name) { throw "$name is already tracked. Run dev-stop.ps1 first." }
    }
    foreach ($port in $BackendPort,$FrontendPort) {
        $probe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
        try { $probe.Start() }
        catch { throw "Cannot bind 127.0.0.1:$port. Check port use and local socket permissions." }
        finally { $probe.Stop() }
    }
    $javaExe = (Get-Command $Java -CommandType Application | Select-Object -First 1).Source
    $nodeExe = (Get-Command 'node.exe' -CommandType Application | Select-Object -First 1).Source
    $vite = Join-Path $DevFrontend 'node_modules/vite/bin/vite.js'
    if (!(Test-Path -LiteralPath $vite -PathType Leaf)) { throw 'Install frontend dependencies with npm ci in frontend first.' }
    if (!$SkipBuild) {
        $mavenExe = (Get-Command $Maven -CommandType Application | Select-Object -First 1).Source
        & $mavenExe @MavenOptions -f (Join-Path $DevBackend 'pom.xml') '-DskipTests' package
        if ($LASTEXITCODE -ne 0) { throw 'Backend build failed. Review the Maven output above.' }
    }
    $jar = Join-Path $DevBackend 'target/studyflow-backend-0.0.1-SNAPSHOT.jar'
    if (!(Test-Path -LiteralPath $jar -PathType Leaf)) { throw 'Backend executable JAR not found. Build without -SkipBuild.' }

    $spring = @("--server.address=127.0.0.1", "--server.port=$BackendPort",
        "--studyflow.logging.directory=`"$DevState`"", "--studyflow.frontend-url=http://127.0.0.1:$FrontendPort",
        "--studyflow.allowed-origins=http://127.0.0.1:$FrontendPort,http://localhost:$FrontendPort")
    if ($Nio2) { $spring += '--studyflow.server.tomcat-nio2=true' }
    $work = $DevBackend
    $javaArgs = @('-jar', "`"$jar`"")
    if ($IsolatedH2) {
        if (!$H2Jar) {
            $roots = @(Join-Path $DevBackend '.m2/repository/com/h2database/h2'), @(Join-Path $HOME '.m2/repository/com/h2database/h2')
            $jars = @(foreach ($root in $roots) {
                if (Test-Path -LiteralPath $root) { Get-ChildItem -LiteralPath $root -File -Recurse -Filter 'h2-*.jar' | Where-Object Name -Match '^h2-[0-9.]+\.jar$' }
            })
            if ($jars.Count -ne 1) { throw 'Pass -H2Jar with the path to the H2 test dependency JAR.' }
            $H2Jar = $jars[0].FullName
        }
        $h2 = (Resolve-Path -LiteralPath $H2Jar).Path
        $work = Join-Path $DevState ([guid]::NewGuid().ToString())
        New-Item -ItemType Directory -Path $work | Out-Null
        $javaArgs = @("`"-Dloader.path=$h2`"", '-cp', "`"$jar`"", 'org.springframework.boot.loader.launch.PropertiesLauncher')
        $spring += @('--spring.profiles.active=isolated-dev', '--spring.config.import=',
            '"--spring.datasource.url=jdbc:h2:mem:studyflow;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE"',
            '--spring.datasource.username=sa', '--spring.datasource.password=', '--spring.datasource.driver-class-name=org.h2.Driver',
            '--spring.flyway.enabled=false', '--spring.sql.init.mode=always', '--spring.sql.init.schema-locations=classpath:schema-h2.sql',
            '--QDRANT_URL=', '--studyflow.ai.allowed-origins=', '--spring.mail.host=')
        Write-Host 'Using isolated, in-memory H2. Real MySQL and Flyway will not be used.'
    }
    $backend = Start-Process -FilePath $javaExe -ArgumentList ($javaArgs + $spring) -WorkingDirectory $work -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput (Join-Path $DevState 'backend.out.log') -RedirectStandardError (Join-Path $DevState 'backend.err.log')
    $launched += $backend
    Save-DevProcess backend $backend
    Wait-DevHealth backend $BackendPort $backend

    $previous = $env:VITE_BACKEND_URL
    try {
        $env:VITE_BACKEND_URL = "http://127.0.0.1:$BackendPort"
        $frontend = Start-Process -FilePath $nodeExe -ArgumentList @("`"$vite`"", '--host', '127.0.0.1', '--port', $FrontendPort, '--strictPort') `
            -WorkingDirectory $DevFrontend -PassThru -WindowStyle Hidden `
            -RedirectStandardOutput (Join-Path $DevState 'frontend.out.log') -RedirectStandardError (Join-Path $DevState 'frontend.err.log')
    } finally { $env:VITE_BACKEND_URL = $previous }
    $launched += $frontend
    Save-DevProcess frontend $frontend
    Wait-DevHealth frontend $FrontendPort $frontend
    Write-Host "Frontend: http://127.0.0.1:$FrontendPort/ (backend proxy health verified)"
    Write-Host "Backend:  http://127.0.0.1:$BackendPort/api/health"
    Write-Host "Logs: $DevState"
} catch {
    foreach ($process in $launched) {
        if (!$process.HasExited) { $process | Stop-Process -ErrorAction SilentlyContinue }
        foreach ($name in 'backend','frontend') {
            $file = Join-Path $DevState "$name.json"
            if (Test-Path -LiteralPath $file) {
                try { if ((Get-Content -Raw -LiteralPath $file | ConvertFrom-Json).pid -eq $process.Id) { Remove-Item -LiteralPath $file } } catch { }
            }
        }
    }
    throw
} finally { $lock.Dispose() }
