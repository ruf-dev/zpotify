import { Button } from '@vervstack/chures';

import cls from '@/dialogs/CoverPicker/components/CoverPickerRow/CoverPickerRow.module.css';
import { splitImagePath } from '@/dialogs/CoverPicker/processes/splitImagePath.ts';
import { buildCoverUrl } from '@/shared/lib/coverUrl.ts';
import type { ImageFileItem } from '@/shared/api/FileService.ts';

interface Props {
    file: ImageFileItem;
    onPick: (file: ImageFileItem) => void;
}

export default function CoverPickerRow({ file, onPick }: Props) {
    const { folder, name } = splitImagePath(file.path);

    function handleClick() {
        onPick(file);
    }

    return (
        <Button className={cls.CoverPickerRowContainer} onClick={handleClick} title={file.path}>
            <img className={cls.Thumbnail} src={buildCoverUrl(file.path)} alt="" loading="lazy" />
            <span className={cls.PathText}>
                <span className={cls.Folder}>{folder}</span>
                <span className={cls.Name}>{name}</span>
            </span>
        </Button>
    );
}
