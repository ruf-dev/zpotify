import cn from 'classnames';

import { HistoryIcon } from '@/assets/icons/HistoryIcon';
import { HomeIcon } from '@/assets/icons/HomeIcon';
import { NavSearchIcon } from '@/assets/icons/NavSearchIcon';
import { UploadsIcon } from '@/assets/icons/UploadsIcon';
import { DownloadIcon } from '@/assets/icons/DownloadIcon';
import { StorageIcon } from '@/assets/icons/StorageIcon';
import cls from '@/pages/segments/SidebarSegment/components/NavItem/NavItem.module.css';

function getNavIcon(id: string) {
    if (id === 'history') return <HistoryIcon />;
    if (id === 'home') return <HomeIcon />;
    if (id === 'search') return <NavSearchIcon />;
    if (id === 'downloads') return <DownloadIcon />;
    if (id === 'storages') return <StorageIcon />;
    return <UploadsIcon />;
}

interface NavItemProps {
    id: string;
    label: string;
    active: boolean;
    isCollapsed: boolean;
    disabled?: boolean;
    hideOnDesktop?: boolean;
    onClick: () => void;
}

export default function NavItem(props: NavItemProps) {
    return (
        <div
            className={cn(cls.NavItem, {
                [cls.active]: props.active,
                [cls.NavItemCollapsed]: props.isCollapsed,
                [cls.NavItemHiddenDesktop]: props.hideOnDesktop,
                [cls.NavItemDisabled]: props.disabled,
            })}
            onClick={props.onClick}
            data-tooltip-id={props.disabled ? 'root-tooltip' : undefined}
            data-tooltip-content={'Not implemented yet'}
        >
            {getNavIcon(props.id)}
            <span
                className={cn(cls.NavItemLabel, {
                    [cls.NavItemLabelHidden]: props.isCollapsed,
                })}
            >
                {props.label}
            </span>
        </div>
    );
}
