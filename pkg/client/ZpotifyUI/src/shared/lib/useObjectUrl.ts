import { useEffect, useState } from 'react';

export function useObjectUrl(file: File | undefined): string | undefined {
    const [url, setUrl] = useState<string | undefined>();

    useEffect(() => {
        if (!file) {
            setUrl(undefined);
            return undefined;
        }

        const objectUrl = URL.createObjectURL(file);
        setUrl(objectUrl);
        return () => URL.revokeObjectURL(objectUrl);
    }, [file]);

    return url;
}
