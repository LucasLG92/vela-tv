"""Separate opt-in Windows tasks for Vela updates and TV reconnection checks."""
from datetime import datetime, timedelta
import json
import os
from pathlib import Path
import subprocess
import sys
from xml.sax.saxutils import escape


def _definition(python_exe: Path, script: Path, *, watch=False) -> str:
    # pythonw keeps the console closed. The task itself remains visible in Task Scheduler.
    runner = Path(python_exe).resolve().with_name('pythonw.exe')
    script = Path(script).resolve()
    if not runner.is_file() or not script.is_file() or script.suffix.lower() != '.py':
        raise RuntimeError('No se encontró pythonw.exe o el actualizador local de Vela.')
    # Task Scheduler expands environment variables and task argument placeholders.
    for path in (runner, script):
        if str(path).startswith('\\\\') or any(s in str(path) for s in ('%', '$(', '"')):
            raise RuntimeError('Usa rutas locales sin variables para el actualizador.')
    args = subprocess.list2cmdline(['-I', '-B', str(script), 'watch' if watch else 'run'])
    # One repeating time trigger is sufficient for the watcher. Adding a logon
    # trigger there would run two probes in the same minute after sign-in.
    minutes = 1 if watch else 240
    start = (datetime.now() + timedelta(minutes=minutes)).isoformat(timespec='seconds')
    logon = '' if watch else '<LogonTrigger><UserId>SELF</UserId><Delay>PT1M</Delay></LogonTrigger>'
    description = 'Open Vela when the configured TV reconnects' if watch else 'GitHub updates for the configured TV'
    return f"""<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
  <RegistrationInfo>
    <Author>Vela</Author>
    <Source>Vela.Tizen.{'Start' if watch else 'Update'}.v1</Source>
    <Description>Vela for Samsung TV · {description}</Description>
  </RegistrationInfo>
  <Triggers>
    {logon}
    <TimeTrigger>
      <StartBoundary>{start}</StartBoundary>
      <Repetition><Interval>{'PT1M' if watch else 'PT4H'}</Interval></Repetition>
    </TimeTrigger>
  </Triggers>
  <Principals>
    <Principal id="User">
      <UserId>SELF</UserId>
      <LogonType>InteractiveToken</LogonType>
      <RunLevel>LeastPrivilege</RunLevel>
    </Principal>
  </Principals>
  <Settings>
    <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
    <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
    <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
    <StartWhenAvailable>true</StartWhenAvailable>
    <RunOnlyIfNetworkAvailable>true</RunOnlyIfNetworkAvailable>
    <Hidden>false</Hidden>
    <WakeToRun>false</WakeToRun>
    <ExecutionTimeLimit>{'PT2M' if watch else 'PT20M'}</ExecutionTimeLimit>
  </Settings>
  <Actions Context="User">
    <Exec>
      <Command>{escape(str(runner))}</Command>
      <Arguments>{escape(args)}</Arguments>
      <WorkingDirectory>{escape(str(script.parent))}</WorkingDirectory>
    </Exec>
  </Actions>
</Task>"""


# The script is constant. File paths and XML are data sent on standard input.
_SCHEDULE = r"""
$ErrorActionPreference = 'Stop'
$request = [Console]::In.ReadToEnd() | ConvertFrom-Json
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$kind = if ($request.watch -eq $true) { 'Start' } else { 'Update' }
$name = 'Vela Tizen ' + $kind + ' ' + $sid
$source = 'Vela.Tizen.' + $kind + '.v1'
$service = New-Object -ComObject 'Schedule.Service'
$service.Connect()
$folder = $service.GetFolder('\')
$task = $null
try {
    $task = $folder.GetTask($name)
} catch {
    if ($_.Exception.GetBaseException().HResult -ne -2147024894) { throw }
}
if ($null -ne $task) {
    $prior = $task.Definition
    $owner = $prior.Principal.UserId
    if ($owner -and $owner -notlike 'S-1-*') {
        $owner = ([Security.Principal.NTAccount]$owner).Translate([Security.Principal.SecurityIdentifier]).Value
    }
    if ($owner -ne $sid -or $prior.RegistrationInfo.Source -ne $source) {
        'foreign'
        exit 0
    }
}
switch ($request.action) {
    'enable' {
        $xml = $request.xml.Replace('<UserId>SELF</UserId>', '<UserId>' + $sid + '</UserId>')
        # TASK_CREATE or TASK_UPDATE only. Use the existing interactive login.
        $flag = if ($null -eq $task) { 2 } else { 4 }
        $task = $folder.RegisterTask($name, $xml, $flag, $sid, $null, 3)
    }
    'disable' {
        if ($null -ne $task) { $folder.DeleteTask($name, 0) }
        $task = $null
    }
    'status' {}
    default { throw 'Unknown operation' }
}
if ($null -ne $task -and $task.Enabled) { 'on' } else { 'off' }
"""


def _schedule(action, xml='', *, watch=False) -> bool:
    if sys.platform != 'win32':
        raise RuntimeError('El programador de actualizaciones necesita Windows.')
    shell = Path(os.environ['SystemRoot']) / 'System32/WindowsPowerShell/v1.0/powershell.exe'
    request = {'action': action, 'xml': xml}
    if watch:
        request['watch'] = True
    try:
        result = subprocess.run(
            [str(shell), '-NoProfile', '-NonInteractive', '-Command', _SCHEDULE],
            input=json.dumps(request).encode('ascii'),
            capture_output=True, timeout=30, check=True,
            creationflags=getattr(subprocess, 'CREATE_NO_WINDOW', 0))
    except (OSError, subprocess.SubprocessError) as exc:
        raise RuntimeError('No se pudo acceder al Programador de tareas de Windows.') from exc
    state = result.stdout.strip()
    if state == b'foreign':
        raise RuntimeError('Ya existe una tarea ajena con ese nombre. Se ha conservado.')
    if state not in (b'on', b'off'):
        raise RuntimeError('Windows no confirmó el estado del actualizador.')
    return state == b'on'


def enable(python_exe: Path, script: Path) -> None:
    if not _schedule('enable', _definition(python_exe, script)):
        raise RuntimeError('La tarea de Vela no se ha activado.')


def disable() -> None:
    if _schedule('disable'):
        raise RuntimeError('La tarea de Vela sigue activa.')


def status() -> bool:
    return _schedule('status')


def enable_start(python_exe: Path, script: Path) -> None:
    definition = _definition(python_exe, script, watch=True)
    if not _schedule('enable', definition, watch=True):
        raise RuntimeError('No se pudo activar la apertura de Vela al recuperar la conexión.')


def disable_start() -> None:
    if _schedule('disable', watch=True):
        raise RuntimeError('La apertura de Vela al recuperar la conexión sigue activa.')


def start_status() -> bool:
    return _schedule('status', watch=True)
