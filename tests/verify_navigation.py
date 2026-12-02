"""Static FXML/controller checks (no network or JavaFX required)."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
java = root / 'src/main/java/controller'
resources = root / 'src/main/resources'
fx = '{http://javafx.com/fxml/1}'
menu = {'Navigation': 'showNavigation', 'Favorite places': 'showFavoritePlaces',
        'Schedule': 'showSchedule', 'Friends': 'showFriends', 'Profile': 'showProfile'}
pages = {'MainView': 'Navigation', 'FavoritePlacesView': 'Favorite places',
         'ScheduleView': 'Schedule', 'FriendsPageView': 'Friends', 'ProfileView': 'Profile',
         'AddNewFriend': None}

shared = (java / 'PageController.java').read_text(encoding='utf-8')
count = 0
for name, active in pages.items():
    view = ET.parse(resources / (name + '.fxml')).getroot()
    controller = view.attrib[fx + 'controller'].split('.')[-1]
    code = (java / (controller + '.java')).read_text(encoding='utf-8')
    assert 'extends PageController' in code, controller
    assert 'extends MainPageController' not in code, controller
    left = next(x for x in view if x.tag.endswith('}left') or x.tag == 'left')
    buttons = {}
    for node in left.iter():
        if node.tag.split('}')[-1] != 'Button':
            continue
        label = node.get('text')
        if not label:
            label = next((n.get('text') for n in node.iter() if n.get('text') in menu), None)
        if label in menu:
            buttons[label] = node.get('onAction')
    assert set(buttons) == set(menu), (name, buttons)
    for label, handler in menu.items():
        expected = None if label == active else '#' + handler
        if name == 'AddNewFriend' and label == 'Friends':
            expected = '#backToFriends'
        assert buttons[label] == expected, (name, label, buttons[label], expected)
        if expected:
            count += 1
for path in resources.glob('*.fxml'):
    view = ET.parse(path).getroot()
    controller = view.get(fx + 'controller')
    if not controller:
        continue
    code = (java / (controller.split('.')[-1] + '.java')).read_text(encoding='utf-8')
    if 'extends PageController' in code:
        code += '\n' + shared
    for node in view.iter():
        for attr, value in node.attrib.items():
            if attr.startswith('on') and value.startswith('#'):
                assert re.search(r'\bvoid\s+' + re.escape(value[1:]) + r'\s*\(', code), (path.name, value)
        if node.tag == fx + 'include':
            assert (resources / node.get('source')).exists(), path.name
    # Every declared @FXML field used by a controller should have an ID, except unused
    # historical fields; verify actual FXML IDs that are declared as fields are unique.
    ids = [n.get(fx + 'id') for n in view.iter() if n.get(fx + 'id')]
    assert len(set(ids)) == len(ids), path.name
print(f'Passed {count} menu transitions; all FXML files parse and event handlers resolve statically.')
