"""Sign, install and start Vela on an explicitly selected Samsung development TV."""
import argparse
from pathlib import Path
import re
import shutil
import subprocess
from xml.etree import ElementTree
from zipfile import BadZipFile
import package


def install(target, profile, cli='tizen', root=package.ROOT):
    if not re.fullmatch(r'[A-Za-z0-9_][A-Za-z0-9_.-]{0,100}', target):
        raise ValueError('Usa el nombre de destino de Device Manager, sin espacios.')
    if not profile:
        raise ValueError('Se requiere un perfil de certificados Samsung para esta TV.')
    tool = shutil.which(cli)
    if not tool:
        raise ValueError('No se encontró la CLI de Tizen. Configura el PATH o usa --tizen.')
    tool = str(Path(tool).resolve())
    app = ElementTree.parse(root / 'web' / 'config.xml').find(
        '{http://tizen.org/ns/widgets}application')
    app_id = app.get('id', '') if app is not None else ''
    if not re.fullmatch(r'[A-Za-z0-9]{10}[.][A-Za-z0-9_]+', app_id):
        raise ValueError('El identificador de Vela no es válido.')
    widget = package.build(root / 'web', root / 'out', profile, tool)
    subprocess.run([tool, 'install', '-t', target, '--name', widget.name, '--', '.'],
                   cwd=widget.parent, check=True)
    subprocess.run([tool, 'run', '-t', target, '-p', app_id], cwd=widget.parent, check=True)
    return widget


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--profile', required=True, help='Perfil de Samsung TV ya creado en el PC')
    parser.add_argument('--target', required=True, help='Destino de Device Manager')
    parser.add_argument('--tizen', default='tizen', help='Ruta a la CLI de Tizen')
    args = parser.parse_args()
    try:
        print(install(args.target, args.profile, args.tizen))
    except (OSError, ValueError, BadZipFile, ElementTree.ParseError, subprocess.CalledProcessError) as err:
        parser.error(str(err))
