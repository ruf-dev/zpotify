import { HistoryDeviceOption } from '@/pages/history/historyHelpers.ts';
import cls from '@/pages/history/components/HistoryFilter/HistoryFilter.module.css';

interface Props {
    options: HistoryDeviceOption[];
    value: string;
    onChange: (value: string) => void;
}

export default function HistoryFilter({ options, value, onChange }: Props) {
    function handleChange(event: React.ChangeEvent<HTMLSelectElement>) {
        onChange(event.target.value);
    }

    return (
        <label className={cls.FilterLabel}>
            <span className={cls.FilterLabelText}>Device</span>
            <select className={cls.FilterSelect} value={value} onChange={handleChange}>
                <option value="">All devices</option>
                {options.map((option) => (
                    <option key={option.key} value={option.key}>
                        {option.label}
                    </option>
                ))}
            </select>
        </label>
    );
}
