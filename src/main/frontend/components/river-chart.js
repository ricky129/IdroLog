import Chart from 'chart.js/auto';

const thresholdLinesPlugin = {
    id: 'thresholdLines',
    afterDatasetsDraw(chart) {
        const { ctx, chartArea, scales: { y } } = chart;
        if (!chartArea || !y) return;

        const thresholds = [
            { value: 2.0, color: '#f5a623', label: 'Allerta Arancione (2.0 m)' },
            { value: 3.0, color: '#fb3640', label: 'Allerta Rossa (3.0 m)' }
        ];

        ctx.save();
        for (const t of thresholds) {
            if (t.value < y.min || t.value > y.max) continue;
            const yPos = y.getPixelForValue(t.value);
            ctx.beginPath();
            ctx.setLineDash([6, 6]);
            ctx.strokeStyle = t.color;
            ctx.lineWidth = 1.5;
            ctx.moveTo(chartArea.left, yPos);
            ctx.lineTo(chartArea.right, yPos);
            ctx.stroke();

            ctx.setLineDash([]);
            ctx.fillStyle = t.color;
            ctx.font = '600 11px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
            ctx.textAlign = 'right';
            ctx.fillText(t.label, chartArea.right - 6, yPos - 5);
        }
        ctx.restore();
    }
};

window.renderRiverChart = (canvas, labels, values, yMax) => {
    if (!canvas) return;

    if (canvas._riverChart) {
        const chart = canvas._riverChart;
        chart.data.labels = labels;
        chart.data.datasets[0].data = values;
        chart.options.scales.y.max = yMax;
        chart.update('none');
        return;
    }

    const ctx = canvas.getContext('2d');
    const gradient = ctx.createLinearGradient(0, 0, 0, 380);
    gradient.addColorStop(0, 'rgba(14, 165, 233, 0.35)');
    gradient.addColorStop(1, 'rgba(14, 165, 233, 0.00)');

    canvas._riverChart = new Chart(ctx, {
        type: 'line',
        data: {
            labels,
            datasets: [{
                label: 'Livello Idrometrico (m)',
                data: values,
                borderColor: '#0ea5e9',
                borderWidth: 3,
                backgroundColor: gradient,
                fill: true,
                tension: 0.35,
                pointRadius: 3,
                pointHoverRadius: 6,
                pointBackgroundColor: '#0ea5e9',
                pointBorderColor: '#ffffff',
                pointBorderWidth: 2
            }]
        },
        options: {
            responsive: true,
            maintainAspectRatio: false,
            interaction: {
                intersect: false,
                mode: 'index'
            },
            plugins: {
                legend: { display: false },
                tooltip: {
                    backgroundColor: '#111827',
                    titleColor: '#ffffff',
                    bodyColor: '#e0f2fe',
                    padding: 10,
                    cornerRadius: 8,
                    callbacks: {
                        label: context => ` Livello: ${context.parsed.y.toFixed(2)} m`
                    }
                }
            },
            scales: {
                x: {
                    grid: { display: false },
                    ticks: {
                        color: '#6b7280',
                        maxTicksLimit: 12,
                        font: { weight: 600, size: 12 }
                    }
                },
                y: {
                    beginAtZero: true,
                    max: yMax,
                    grid: {
                        color: '#f3f4f6'
                    },
                    ticks: {
                        color: '#6b7280',
                        font: { weight: 600, size: 12 },
                        callback: value => `${Number(value).toFixed(2)} m`
                    }
                }
            }
        },
        plugins: [thresholdLinesPlugin]
    });
};
