import cls from '@/pages/history/components/HistorySkeleton/HistorySkeleton.module.css';

const SKELETON_ROWS = [0, 1, 2, 3, 4, 5];

export default function HistorySkeleton() {
    return (
        <div className={cls.HistorySkeletonContainer} role="status" aria-label="Loading history">
            {SKELETON_ROWS.map((index) => (
                <div key={index} className={cls.SkeletonRow}>
                    {index % 3 === 0 && <div className={cls.SkeletonDivider} />}
                    <div className={cls.SkeletonTitleLine} />
                    <div className={cls.SkeletonMetaLine} />
                </div>
            ))}
        </div>
    );
}
