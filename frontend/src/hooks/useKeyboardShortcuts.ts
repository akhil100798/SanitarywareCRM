import { useEffect } from 'react';

export interface KeyboardShortcutsOptions {
    /** Called when '/' is pressed outside editable controls. Defaults to focusing [data-search-input="true"]. */
    onFocusSearch?: () => void;
    /** Called when 'Escape' is pressed. */
    onEscape?: () => void;
    /** Optional target selector for default search focus. */
    searchSelector?: string;
}

const isEditableElement = (target: EventTarget | null): boolean => {
    if (!(target instanceof HTMLElement)) return false;
    const tag = target.tagName;
    return (
        tag === 'INPUT'
        || tag === 'TEXTAREA'
        || tag === 'SELECT'
        || target.isContentEditable
    );
};

/**
 * Registers global keyboard shortcuts ('/' focuses search, 'Escape' closes active modals).
 */
export function useKeyboardShortcuts(options: KeyboardShortcutsOptions = {}): void {
    const {
        onFocusSearch,
        onEscape,
        searchSelector = '[data-search-input="true"]',
    } = options;

    useEffect(() => {
        const handleKeyDown = (event: KeyboardEvent) => {
            if (event.key === '/' && !event.ctrlKey && !event.metaKey && !event.altKey) {
                if (isEditableElement(event.target)) return;
                if (onFocusSearch) {
                    event.preventDefault();
                    onFocusSearch();
                    return;
                }
                const searchInput = document.querySelector<HTMLElement>(searchSelector);
                if (searchInput) {
                    event.preventDefault();
                    searchInput.focus();
                }
                return;
            }

            if (event.key === 'Escape' && onEscape) {
                onEscape();
            }
        };

        window.addEventListener('keydown', handleKeyDown);
        return () => window.removeEventListener('keydown', handleKeyDown);
    }, [onFocusSearch, onEscape, searchSelector]);
}

export default useKeyboardShortcuts;
