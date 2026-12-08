import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent } from "react";
import { createPortal } from "react-dom";

export interface MenuPosition { x: number; y: number; opener: HTMLElement | null }
type MenuAction = { label: string; action: () => void } | { label: string; disabled: true };
type MenuBranch = { label: string; children: MenuAction[] };

function focusMenuItem(menu: HTMLElement, event: KeyboardEvent) {
  if (!["ArrowDown", "ArrowUp", "Home", "End"].includes(event.key)) return;
  event.preventDefault();
  const buttons = Array.from(menu.querySelectorAll<HTMLButtonElement>("button:enabled"));
  const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
  buttons[event.key === "Home" ? 0 : event.key === "End" ? buttons.length - 1 :
    (index + (event.key === "ArrowDown" ? 1 : -1) + buttons.length) % buttons.length]?.focus();
}

export function ContextMenu({ position, label, items, onClose }: {
  position: MenuPosition; label: string; items: (MenuAction | MenuBranch)[]; onClose: (restoreFocus: boolean) => void;
}) {
  const surface = useRef<HTMLDivElement>(null);
  const element = useRef<HTMLDivElement>(null);
  const submenuElement = useRef<HTMLDivElement>(null);
  const [openBranch, setOpenBranch] = useState<{
    item: MenuBranch; trigger: HTMLButtonElement; position: MenuPosition; focus: boolean;
  } | null>(null);
  const branch = openBranch?.position === position ? openBranch : null;
  const showBranch = (item: MenuBranch, trigger: HTMLButtonElement, focus: boolean) => {
    setOpenBranch({ item, trigger, position, focus });
  };

  useLayoutEffect(() => {
    const node = element.current!;
    const bounds = node.getBoundingClientRect();
    node.style.left = `${Math.max(4, Math.min(position.x, innerWidth - bounds.width - 4))}px`;
    node.style.top = `${Math.max(4, Math.min(position.y, innerHeight - bounds.height - 4))}px`;
    node.querySelector<HTMLButtonElement>("button:enabled")?.focus();
  }, [position]);

  useLayoutEffect(() => {
    const node = submenuElement.current;
    if (!branch || !node) return;
    const trigger = branch.trigger.getBoundingClientRect();
    const menu = element.current!.getBoundingClientRect();
    const bounds = node.getBoundingClientRect();
    let left = menu.right;
    let top = trigger.top;
    if (left + bounds.width > innerWidth - 4) {
      left = menu.left - bounds.width;
      if (left < 4) {
        left = menu.left;
        top = menu.bottom + bounds.height <= innerHeight - 4 ? menu.bottom : menu.top - bounds.height;
      }
    }
    node.style.left = `${Math.max(4, Math.min(left, innerWidth - bounds.width - 4))}px`;
    node.style.top = `${Math.max(4, Math.min(top, innerHeight - bounds.height - 4))}px`;
    if (branch.focus) node.querySelector<HTMLButtonElement>("button:enabled")?.focus();
  }, [branch]);

  useEffect(() => {
    const outside = (event: PointerEvent | FocusEvent) => { if (!surface.current?.contains(event.target as Node)) onClose(false); };
    const escape = (event: globalThis.KeyboardEvent) => { if (event.key === "Escape") { event.preventDefault(); onClose(true); } };
    const close = () => onClose(false);
    document.addEventListener("pointerdown", outside);
    document.addEventListener("focusin", outside);
    document.addEventListener("keydown", escape);
    window.addEventListener("scroll", close, true);
    window.addEventListener("resize", close);
    return () => {
      document.removeEventListener("pointerdown", outside); document.removeEventListener("focusin", outside);
      document.removeEventListener("keydown", escape); window.removeEventListener("scroll", close, true); window.removeEventListener("resize", close);
    };
  }, [onClose]);
  return createPortal(<div ref={surface}>
    <div ref={element} className="chapter-context-menu" role="menu" aria-label={label}
      onKeyDown={(event) => focusMenuItem(event.currentTarget, event)}>
      {items.map((item) => "children" in item ? <button key={item.label} type="button" role="menuitem"
        aria-haspopup="menu" aria-expanded={branch?.item.label === item.label}
        onMouseEnter={(event) => showBranch(item, event.currentTarget, false)}
        onClick={(event) => showBranch(item, event.currentTarget, true)}
        onKeyDown={(event) => {
          if (event.key !== "ArrowRight") return;
          event.preventDefault();
          showBranch(item, event.currentTarget, true);
        }}>{item.label}<span aria-hidden="true">▸</span></button> :
        <button key={item.label} type="button" role="menuitem" disabled={"disabled" in item}
          onPointerEnter={() => setOpenBranch(null)} onClick={"action" in item ? item.action : undefined}>{item.label}</button>)}
    </div>
    {branch && <div ref={submenuElement} className="chapter-context-menu" role="menu" aria-label={branch.item.label}
      onKeyDown={(event) => {
        if (event.key === "ArrowLeft") {
          event.preventDefault();
          branch.trigger.focus();
          setOpenBranch(null);
        } else {
          focusMenuItem(event.currentTarget, event);
        }
      }}>
      {branch.item.children.map((item) => <button key={item.label} type="button" role="menuitem" disabled={"disabled" in item}
        onClick={"action" in item ? item.action : undefined}>{item.label}</button>)}
    </div>}
  </div>, document.body);
}
