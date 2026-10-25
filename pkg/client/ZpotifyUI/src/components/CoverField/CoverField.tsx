import { useState } from 'react';
import cn from 'classnames';

import cls from '@/components/CoverField/CoverField.module.css';
import { UploadArrowIcon } from '@/assets/icons/UploadArrowIcon.tsx';
import { ZLogoIcon } from '@/assets/icons/ZLogoIcon.tsx';
import CoverUploadProgress from '@/components/CoverUploadProgress/CoverUploadProgress.tsx';

interface CoverFieldProps {
    onClick: () => void;
    coverUrl?: string;
    uploadProgress?: number;
    disabled?: boolean;
}

export default function CoverField({ onClick, coverUrl, uploadProgress, disabled }: CoverFieldProps) {
    const [hover, setHover] = useState(false);

    function handleClick() {
        if (disabled) return;
        onClick();
    }

    function handleMouseEnter() {
        setHover(true);
    }

    function handleMouseLeave() {
        setHover(false);
    }

    const hasImage = Boolean(coverUrl);

    return (
        <div
            className={cn(cls.CoverFieldContainer, hasImage ? cls.HasImage : cls.NoImage)}
            onClick={handleClick}
            onMouseEnter={handleMouseEnter}
            onMouseLeave={handleMouseLeave}
        >
            {hasImage ? (
                <img key={coverUrl} src={coverUrl} alt="playlist cover" className={cn(cls.CoverImage, cls.Dissolve)} />
            ) : (
                <ZLogoIcon />
            )}

            {uploadProgress !== undefined && <CoverUploadProgress progress={uploadProgress} />}

            {hover && (
                <div className={cn(cls.HoverOverlay, hasImage ? cls.OverlayRounded : cls.OverlayCircle)}>
                    <UploadArrowIcon />
                    <span className={cls.OverlayLabel}>{hasImage ? 'change' : 'add cover'}</span>
                </div>
            )}
        </div>
    );
}
