import re,sys,glob,os
# Heuristic compile audit: every identifier from a known API table used in a file must be imported
# (or the file uses a wildcard / fully qualified name / is in the defining package).
API = {
 # layout
 'Box':'androidx.compose.foundation.layout.Box','Column':'androidx.compose.foundation.layout.Column','Row':'androidx.compose.foundation.layout.Row',
 'Spacer':'androidx.compose.foundation.layout.Spacer','FlowRow':'androidx.compose.foundation.layout.FlowRow',
 'PaddingValues':'androidx.compose.foundation.layout.PaddingValues','Arrangement':'androidx.compose.foundation.layout.Arrangement',
 'ColumnScope':'androidx.compose.foundation.layout.ColumnScope','RowScope':'androidx.compose.foundation.layout.RowScope',
 'WindowInsets':'androidx.compose.foundation.layout.WindowInsets',
 # modifiers (functions, used as .name( )
 '.fillMaxSize(':'androidx.compose.foundation.layout.fillMaxSize','.fillMaxWidth(':'androidx.compose.foundation.layout.fillMaxWidth',
 '.padding(':'androidx.compose.foundation.layout.padding','.size(':'androidx.compose.foundation.layout.size','.height(':'androidx.compose.foundation.layout.height',
 '.width(':'androidx.compose.foundation.layout.width','.widthIn(':'androidx.compose.foundation.layout.widthIn','.heightIn(':'androidx.compose.foundation.layout.heightIn',
 '.wrapContentHeight(':'androidx.compose.foundation.layout.wrapContentHeight','.consumeWindowInsets(':'androidx.compose.foundation.layout.consumeWindowInsets',
 '.verticalScroll(':'androidx.compose.foundation.verticalScroll','.horizontalScroll(':'androidx.compose.foundation.horizontalScroll',
 '.clickable(':'androidx.compose.foundation.clickable','.combinedClickable(':'androidx.compose.foundation.combinedClickable','.background(':'androidx.compose.foundation.background',
 '.selectable(':'androidx.compose.foundation.selection.selectable','.toggleable(':'androidx.compose.foundation.selection.toggleable',
 '.semantics':'androidx.compose.ui.semantics.semantics',
 'rememberScrollState(':'androidx.compose.foundation.rememberScrollState',
 # lazy
 'LazyColumn':'androidx.compose.foundation.lazy.LazyColumn','LazyRow':'androidx.compose.foundation.lazy.LazyRow',
 'rememberLazyListState':'androidx.compose.foundation.lazy.rememberLazyListState',
 # material3
 'Scaffold':'androidx.compose.material3.Scaffold','Icon(':'androidx.compose.material3.Icon','IconButton':'androidx.compose.material3.IconButton',
 'Text(':'androidx.compose.material3.Text','TextButton':'androidx.compose.material3.TextButton','OutlinedButton':'androidx.compose.material3.OutlinedButton',
 'Button(':'androidx.compose.material3.Button','MaterialTheme':'androidx.compose.material3.MaterialTheme','Surface(':'androidx.compose.material3.Surface',
 'AlertDialog':'androidx.compose.material3.AlertDialog','Checkbox':'androidx.compose.material3.Checkbox','RadioButton':'androidx.compose.material3.RadioButton',
 'Switch(':'androidx.compose.material3.Switch','SnackbarHost(':'androidx.compose.material3.SnackbarHost','SnackbarHostState':'androidx.compose.material3.SnackbarHostState',
 'HorizontalDivider':'androidx.compose.material3.HorizontalDivider','LinearProgressIndicator':'androidx.compose.material3.LinearProgressIndicator',
 'NavigationBar(':'androidx.compose.material3.NavigationBar','NavigationBarItem':'androidx.compose.material3.NavigationBarItem',
 'NavigationRail(':'androidx.compose.material3.NavigationRail','NavigationRailItem':'androidx.compose.material3.NavigationRailItem',
 'OutlinedTextField':'androidx.compose.material3.OutlinedTextField','DropdownMenu(':'androidx.compose.material3.DropdownMenu','DropdownMenuItem':'androidx.compose.material3.DropdownMenuItem',
 'TopAppBar(':'androidx.compose.material3.TopAppBar','FloatingActionButton':'androidx.compose.material3.FloatingActionButton',
 # runtime
 'remember(':'androidx.compose.runtime.remember','remember {':'androidx.compose.runtime.remember','mutableStateOf':'androidx.compose.runtime.mutableStateOf',
 'LaunchedEffect':'androidx.compose.runtime.LaunchedEffect','DisposableEffect':'androidx.compose.runtime.DisposableEffect',
 'rememberCoroutineScope':'androidx.compose.runtime.rememberCoroutineScope','rememberUpdatedState':'androidx.compose.runtime.rememberUpdatedState',
 'CompositionLocalProvider':'androidx.compose.runtime.CompositionLocalProvider',
 # ui
 'Alignment':'androidx.compose.ui.Alignment','Modifier':'androidx.compose.ui.Modifier','Color.':'androidx.compose.ui.graphics.Color',
 'ImageVector':'androidx.compose.ui.graphics.vector.ImageVector','TextOverflow':'androidx.compose.ui.text.style.TextOverflow','TextAlign':'androidx.compose.ui.text.style.TextAlign',
 'FontWeight':'androidx.compose.ui.text.font.FontWeight','Role.':'androidx.compose.ui.semantics.Role','LocalContext':'androidx.compose.ui.platform.LocalContext',
 'ContentScale':'androidx.compose.ui.layout.ContentScale',
 'hiltViewModel':'androidx.hilt.navigation.compose.hiltViewModel','collectAsStateWithLifecycle':'androidx.lifecycle.compose.collectAsStateWithLifecycle',
 # dp
 '.dp':'androidx.compose.ui.unit.dp',
}
DS_PKG='com.patronhubdevs.filemanager.core.designsystem'
DS = ['AppTopBar','BrandMark','SectionHeader','StorageOverviewCard','StorageCategoryItem','FileListItem','FileGridItem','BreadcrumbBar','SettingsGroup','SettingsItem','SettingsSwitchItem','SettingsDivider','FileOperationDialog','OperationProgressBar','isWideLayout','Spacing','Dimens','IconSize','LoadingState','ErrorState','EmptyState','ConfirmDialog']
bad=0
import subprocess
files=sys.argv[1:] or subprocess.check_output(['git','ls-files','*.kt'],text=True).split()
if not files: sys.exit('no Kotlin files found: run from the repo root')
for f in files:
    s=open(f).read()
    pkg=re.search(r'^package (\S+)',s,re.M).group(1)
    body='\n'.join(l for l in s.split('\n') if not l.startswith('import ') and not l.startswith('package '))
    body=re.sub(r'"(?:\\.|[^"\\])*"','""',body)          # strip string literals
    body=re.sub(r'//.*','',body); body=re.sub(r'/\*.*?\*/','',body,flags=re.S)
    imports=set(re.findall(r'^import (\S+)',s,re.M))
    wild={i[:-2] for i in imports if i.endswith('.*')}
    def ok(fq):
        if fq in imports: return True
        base=fq.rsplit('.',1)[0]
        return base in wild or fq.startswith(pkg+'.') and fq.rsplit('.',1)[0]==pkg
    for key,fq in API.items():
        needle=key
        if key.startswith('.'):
            used = needle in body
        elif key.endswith('(') or key.endswith('{') or key.endswith('.'):
            used = re.search(r'(?<![\w.])'+re.escape(key[:-1])+re.escape(key[-1]),body) is not None
        else:
            used = re.search(r'(?<![\w.])'+re.escape(key)+r'\b',body) is not None
        if used and not ok(fq):
            # fully-qualified usage in body?
            if fq in s.replace('import '+fq,''): continue
            print(f"{os.path.relpath(f)}: uses {key.strip('.(){ ')} -> missing import {fq}"); bad+=1
    for n in DS:
        if re.search(r'(?<![\w.])'+n+r'\b',body) and f'{DS_PKG}.{n}' not in imports and pkg!=DS_PKG and DS_PKG+'.*' not in imports:
            print(f"{os.path.relpath(f)}: uses designsystem {n} -> missing import"); bad+=1
print("potential issues:",bad)
