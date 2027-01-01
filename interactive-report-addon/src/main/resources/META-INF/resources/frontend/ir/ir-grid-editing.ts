/**
 * Keyboard use of the interactive grid, as in a spreadsheet:
 * Enter or F2 starts editing the focused cell, Enter moves down, Shift+Enter up, Tab to the next cell, Escape stops.
 */
type Grid = HTMLElement & {
  getEventContext(e: Event): { section?: string; item?: { key: string }; column?: HTMLElement };
  irReady?: boolean;
};

const fields = (grid: HTMLElement) =>
  [...grid.querySelectorAll<HTMLElement>('.ir-cell-field')]
    .filter((f) => f.offsetParent !== null)
    .sort((a, b) => a.getBoundingClientRect().left - b.getBoundingClientRect().left);

const isOpen = (field: any) => !!field.opened || !!field.querySelector?.('[opened]');

function onKey(grid: Grid, e: KeyboardEvent) {
  const send = (detail: object) => grid.dispatchEvent(new CustomEvent('ir-edit', { detail }));
  const field = e.composedPath().find((n) => (n as HTMLElement).classList?.contains('ir-cell-field')) as HTMLElement;
  if (field) {
    if (isOpen(field) || !['Enter', 'Escape', 'Tab'].includes(e.key)) {
      return;
    }
    const all = fields(grid);
    const next = all[all.indexOf(field) + (e.shiftKey ? -1 : 1)];
    e.preventDefault();
    e.stopPropagation();
    if (e.key === 'Tab' && next) {
      next.focus();
      return;
    }
    // Leaving the field sends its value first, so the server has it when it handles the move.
    (field as any).blur?.();
    (document.activeElement as HTMLElement | null)?.blur();
    send({ action: e.key === 'Escape' ? 'stop' : e.shiftKey ? 'up' : 'down', wrap: e.key === 'Tab', key: '', column: '' });
  } else if (e.key === 'Enter' || e.key === 'F2') {
    const c = grid.getEventContext(e);
    const column = c.column?.getAttribute('data-column');
    if (c.section === 'body' && c.item && column) {
      e.preventDefault();
      e.stopPropagation();
      send({ action: 'start', wrap: false, key: c.item.key, column });
    }
  }
}

(window as any).Vaadin ??= {};
(window as any).Vaadin.InteractiveGrid = {
  init(grid: Grid) {
    if (!grid.irReady) {
      grid.irReady = true;
      grid.addEventListener('keydown', (e) => onKey(grid, e), true);
    }
  },
  /** Opens the context menu of the row below a button in it. */
  menu(e: Event) {
    const button = e.currentTarget as HTMLElement;
    const box = button.getBoundingClientRect();
    e.stopPropagation();
    button.dispatchEvent(
      new MouseEvent('contextmenu', { bubbles: true, composed: true, cancelable: true, clientX: box.left, clientY: box.bottom }),
    );
  },
  /** Asks before the browser leaves a page with unsaved changes. */
  guard(host: HTMLElement & { irGuard?: (e: BeforeUnloadEvent) => void }, dirty: boolean) {
    if (dirty && !host.irGuard) {
      host.irGuard = (e) => {
        if (host.isConnected) {
          e.preventDefault();
        }
      };
      window.addEventListener('beforeunload', host.irGuard);
    } else if (!dirty && host.irGuard) {
      window.removeEventListener('beforeunload', host.irGuard);
      host.irGuard = undefined;
    }
  },
};
