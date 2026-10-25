import cls from '@/dialogs/CoverPicker/components/CoverPickerSkeleton/CoverPickerSkeleton.module.css';

const SKELETON_ROW_COUNT = 5;
const SKELETON_ROW_KEYS = Array.from({ length: SKELETON_ROW_COUNT }, (_, idx) => idx);

export default function CoverPickerSkeleton() {
    return (
        <div className={cls.CoverPickerSkeletonContainer} aria-busy="true" aria-label="Loading images">
            {SKELETON_ROW_KEYS.map((key) => (
                <div key={key} className={cls.Row}>
                    <div className={cls.ThumbnailBlock} />
                    <div className={cls.TextBlock} />
                </div>
            ))}
        </div>
    );
}
