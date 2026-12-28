using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Shapes;

namespace Memento.App.Controls.Brand;

/// <summary>
/// Isolated replaceable logo host implementing the 64x64 coordinate contract from DESIGN.md §G.2.
/// Future logo artwork only needs to update BrandLogoMark.xaml without rewriting the opening animation.
/// </summary>
public partial class BrandLogoMark : UserControl
{
    public const double ArtworkSize = 64.0;
    public const bool IsTemporaryPlaceholder = true;

    public BrandLogoMark()
    {
        InitializeComponent();
    }

    public IReadOnlyList<Shape> PrimaryStrokes => FindShapesByTag("primary");
    public IReadOnlyList<Shape> SecondaryStrokes => FindShapesByTag("secondary");
    public IReadOnlyList<Shape> FilledShapes => FindShapesByTag("fill");

    public void ResetToFinalFrame()
    {
        foreach (var shape in AllArtworkShapes())
        {
            shape.BeginAnimation(Shape.StrokeDashOffsetProperty, null);
            shape.BeginAnimation(OpacityProperty, null);
            shape.StrokeDashOffset = 0;
            shape.Opacity = 1.0;
        }
    }

    public void PrepareForStrokeAnimation()
    {
        foreach (var shape in PrimaryStrokes)
        {
            // Normalized length approximating perimeter of primary mark (48x48 rounded rect ~168 -> 180)
            double len = GetNormalizedLength(shape, 180.0);
            shape.StrokeDashArray = [len / Math.Max(0.5, shape.StrokeThickness), len / Math.Max(0.5, shape.StrokeThickness)];
            shape.StrokeDashOffset = len / Math.Max(0.5, shape.StrokeThickness);
            shape.Opacity = 1.0;
        }

        foreach (var shape in SecondaryStrokes)
        {
            // Normalized length approximating secondary arc (~66 -> 90)
            double len = GetNormalizedLength(shape, 90.0);
            shape.StrokeDashArray = [len / Math.Max(0.5, shape.StrokeThickness), len / Math.Max(0.5, shape.StrokeThickness)];
            shape.StrokeDashOffset = len / Math.Max(0.5, shape.StrokeThickness);
            shape.Opacity = 1.0;
        }

        foreach (var shape in FilledShapes)
        {
            shape.Opacity = 0.0;
        }
    }

    private static double GetNormalizedLength(Shape shape, double defaultLength)
    {
        if (shape is Rectangle r && r.Width > 0 && r.Height > 0)
        {
            double cr = Math.Min(r.RadiusX, Math.Min(r.Width, r.Height) / 2.0);
            return 2.0 * (r.Width - 2 * cr + r.Height - 2 * cr) + 2.0 * Math.PI * cr;
        }
        if (shape is Path p && p.Data is not null)
        {
            var flat = p.Data.GetFlattenedPathGeometry();
            double total = 0.0;
            foreach (var fig in flat.Figures)
            {
                var prev = fig.StartPoint;
                foreach (var seg in fig.Segments)
                {
                    if (seg is PolyLineSegment pls)
                    {
                        foreach (var pt in pls.Points)
                        {
                            total += (pt - prev).Length;
                            prev = pt;
                        }
                    }
                    else if (seg is LineSegment ls)
                    {
                        total += (ls.Point - prev).Length;
                        prev = ls.Point;
                    }
                }
            }
            if (total > 0.1) return total;
        }
        return defaultLength;
    }

    private IReadOnlyList<Shape> FindShapesByTag(string tag)
    {
        var list = new List<Shape>();
        foreach (var child in ArtworkCanvas.Children)
        {
            if (child is Shape s && string.Equals(s.Tag as string, tag, StringComparison.OrdinalIgnoreCase))
                list.Add(s);
        }
        return list;
    }

    private IEnumerable<Shape> AllArtworkShapes() =>
        ArtworkCanvas.Children.OfType<Shape>();
}
